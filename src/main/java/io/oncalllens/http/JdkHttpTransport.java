package io.oncalllens.http;

import io.oncalllens.security.SecretRedactor;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPInputStream;

public final class JdkHttpTransport implements HttpTransport {
    private final HttpClient client;
    private final SecretRedactor redactor;
    private final boolean insecureSkipTlsVerify;

    public JdkHttpTransport(SecretRedactor redactor) {
        this(redactor, null, false);
    }

    public JdkHttpTransport(SecretRedactor redactor, SSLContext sslContext, boolean insecureSkipTlsVerify) {
        this.redactor = redactor;
        this.insecureSkipTlsVerify = insecureSkipTlsVerify;
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .proxy(new EnvProxySelector());
        if (sslContext != null) {
            builder.sslContext(sslContext);
        }
        this.client = builder.build();
    }

    public static SSLContext configuredSslContext() {
        String bundle = firstEnv("ONCALL_LENS_CA_BUNDLE", "SSL_CERT_FILE");
        if (bundle == null || bundle.isBlank()) {
            return null;
        }
        return caBundleContext(Path.of(bundle));
    }

    public static SSLContext caBundleContext(Path bundle) {
        try {
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null);
            int index = 0;
            try (InputStream in = Files.newInputStream(bundle)) {
                for (java.security.cert.Certificate cert : factory.generateCertificates(in)) {
                    store.setCertificateEntry("ca-" + index++, cert);
                }
            }
            if (index == 0) {
                throw new IllegalStateException("CA bundle contains no certificates: " + bundle);
            }
            TrustManagerFactory custom = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            custom.init(store);
            TrustManagerFactory system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            system.init((KeyStore) null);
            X509TrustManager customTrust = firstX509(custom.getTrustManagers());
            X509TrustManager systemTrust = firstX509(system.getTrustManagers());
            SSLContext ssl = SSLContext.getInstance("TLS");
            ssl.init(null, new TrustManager[]{new X509TrustManager() {
                @Override public void checkClientTrusted(X509Certificate[] chain, String authType) throws java.security.cert.CertificateException {
                    systemTrust.checkClientTrusted(chain, authType);
                }
                @Override public void checkServerTrusted(X509Certificate[] chain, String authType) throws java.security.cert.CertificateException {
                    try {
                        systemTrust.checkServerTrusted(chain, authType);
                    } catch (java.security.cert.CertificateException ignored) {
                        customTrust.checkServerTrusted(chain, authType);
                    }
                }
                @Override public X509Certificate[] getAcceptedIssuers() {
                    X509Certificate[] left = systemTrust.getAcceptedIssuers();
                    X509Certificate[] right = customTrust.getAcceptedIssuers();
                    X509Certificate[] all = new X509Certificate[left.length + right.length];
                    System.arraycopy(left, 0, all, 0, left.length);
                    System.arraycopy(right, 0, all, left.length, right.length);
                    return all;
                }
            }}, new SecureRandom());
            return ssl;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load CA bundle " + bundle, e);
        }
    }

    public static SSLContext insecureSslContext() {
        try {
            TrustManager[] trustAll = new TrustManager[]{
                    new X509TrustManager() {
                        @Override public void checkClientTrusted(X509Certificate[] chain, String authType) {}
                        @Override public void checkServerTrusted(X509Certificate[] chain, String authType) {}
                        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                    }
            };
            SSLContext ssl = SSLContext.getInstance("TLS");
            ssl.init(null, trustAll, new SecureRandom());
            return ssl;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to build insecure TLS context", e);
        }
    }

    @Override
    public HttpTransport.HttpResponse send(String method, String url, Map<String, String> headers, String body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSeconds()));
            if (headers != null) {
                headers.forEach((name, value) -> {
                    if (name != null && value != null && !restricted(name)) {
                        builder.header(name, value);
                    }
                });
            }
            HttpRequest.BodyPublisher publisher = body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body);
            builder.method(method, publisher);
            java.net.http.HttpResponse<byte[]> response = client.send(builder.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            java.util.Map<String, String> responseHeaders = new java.util.LinkedHashMap<>();
            response.headers().map().forEach((name, values) -> {
                if (name != null && values != null && !values.isEmpty()) {
                    responseHeaders.put(name, values.getFirst());
                }
            });
            return new HttpTransport.HttpResponse(response.statusCode(), decodeBody(response.body(), responseHeaders), responseHeaders);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConnectorException("HTTP request interrupted: " + redactor.redact(url), e);
        } catch (Exception e) {
            throw new ConnectorException("HTTP request failed: " + redactor.redact(e.getMessage()), e);
        }
    }

    public boolean insecureSkipTlsVerify() {
        return insecureSkipTlsVerify;
    }

    static long timeoutSeconds() {
        String raw = System.getenv("ONCALL_LENS_HTTP_TIMEOUT_SECONDS");
        if (raw == null || raw.isBlank()) {
            return 30;
        }
        try {
            return Math.max(1, Long.parseLong(raw.trim()));
        } catch (NumberFormatException e) {
            return 30;
        }
    }

    private static X509TrustManager firstX509(TrustManager[] managers) {
        for (TrustManager manager : managers) {
            if (manager instanceof X509TrustManager trust) {
                return trust;
            }
        }
        throw new IllegalStateException("No X509 trust manager available");
    }

    public static String decodeBody(byte[] body, Map<String, String> headers) throws Exception {
        if (body == null || body.length == 0) {
            return "";
        }
        String encoding = null;
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase("Content-Encoding")) {
                    encoding = entry.getValue();
                }
            }
        }
        byte[] decoded = body;
        if (encoding != null && encoding.toLowerCase(Locale.ROOT).contains("gzip")) {
            try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(body))) {
                decoded = gzip.readAllBytes();
            }
        }
        return new String(decoded, StandardCharsets.UTF_8);
    }

    static String firstEnv(String... names) {
        for (String name : names) {
            String property = System.getProperty(name);
            if (property != null && !property.isBlank()) {
                return property.trim();
            }
            String value = System.getenv(name);
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static boolean restricted(String name) {
        String lower = name.toLowerCase(java.util.Locale.ROOT);
        return lower.equals("host") || lower.equals("connection") || lower.equals("content-length")
                || lower.equals("expect") || lower.equals("upgrade");
    }

    public static final class EnvProxySelector extends ProxySelector {
        @Override
        public List<Proxy> select(URI uri) {
            if (uri == null || uri.getHost() == null) {
                return List.of(Proxy.NO_PROXY);
            }
            if (bypassed(uri.getHost())) {
                return List.of(Proxy.NO_PROXY);
            }
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String raw = "https".equals(scheme)
                    ? firstEnv("HTTPS_PROXY", "https_proxy", "HTTP_PROXY", "http_proxy")
                    : firstEnv("HTTP_PROXY", "http_proxy");
            if (raw == null) {
                return List.of(Proxy.NO_PROXY);
            }
            URI proxy = URI.create(raw.contains("://") ? raw : "http://" + raw);
            int port = proxy.getPort() > 0 ? proxy.getPort() : 80;
            return List.of(new Proxy(Proxy.Type.HTTP, new InetSocketAddress(proxy.getHost(), port)));
        }

        @Override
        public void connectFailed(URI uri, SocketAddress sa, java.io.IOException ioe) {
            // The next request selects the proxy again.
        }

        public static boolean bypassed(String host) {
            String noProxy = firstEnv("NO_PROXY", "no_proxy");
            if (noProxy == null || host == null) {
                return false;
            }
            String target = host.toLowerCase(Locale.ROOT);
            for (String part : noProxy.split(",")) {
                String rule = part.trim().toLowerCase(Locale.ROOT);
                if (rule.isEmpty()) {
                    continue;
                }
                if ("*".equals(rule) || target.equals(rule) || target.endsWith(rule.startsWith(".") ? rule : "." + rule)) {
                    return true;
                }
            }
            return false;
        }
    }
}
