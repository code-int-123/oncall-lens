package io.oncalllens.http;

import io.oncalllens.security.SecretRedactor;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Map;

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
                .followRedirects(HttpClient.Redirect.NORMAL);
        if (sslContext != null) {
            builder.sslContext(sslContext);
        }
        this.client = builder.build();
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
                    .timeout(Duration.ofSeconds(30));
            if (headers != null) {
                headers.forEach(builder::header);
            }
            HttpRequest.BodyPublisher publisher = body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body);
            builder.method(method, publisher);
            java.net.http.HttpResponse<String> response = client.send(builder.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpTransport.HttpResponse(response.statusCode(), response.body());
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
}
