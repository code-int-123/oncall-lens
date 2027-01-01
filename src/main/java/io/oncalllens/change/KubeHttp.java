package io.oncalllens.change;

import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.security.SecretRedactor;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import java.io.ByteArrayInputStream;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;

public final class KubeHttp {
    private KubeHttp() {}

    public static JsonHttp create(KubeConfig kube, SecretRedactor redactor) {
        if (kube == null) {
            return new JsonHttp(new JdkHttpTransport(redactor), redactor);
        }
        SSLContext ssl = sslContext(kube.caCert, kube.insecureSkipTlsVerify);
        return new JsonHttp(new JdkHttpTransport(redactor, ssl, kube.insecureSkipTlsVerify), redactor);
    }

    static SSLContext sslContext(byte[] caCert, boolean insecure) {
        try {
            if (insecure) {
                return JdkHttpTransport.insecureSslContext();
            }
            if (caCert == null || caCert.length == 0) {
                return null;
            }
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            X509Certificate cert = (X509Certificate) factory.generateCertificate(new ByteArrayInputStream(caCert));
            KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null);
            store.setCertificateEntry("kube-ca", cert);
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(store);
            SSLContext ssl = SSLContext.getInstance("TLS");
            ssl.init(null, tmf.getTrustManagers(), null);
            return ssl;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to build Kubernetes TLS context", e);
        }
    }
}
