package io.oncalllens.change;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Minimal kubeconfig reader: current context server, token, namespace, and CA.
 */
public final class KubeConfig {
    public final String server;
    public final String token;
    public final String namespace;
    public final byte[] caCert;
    public final boolean insecureSkipTlsVerify;

    public KubeConfig(String server, String token, String namespace, byte[] caCert, boolean insecureSkipTlsVerify) {
        this.server = server;
        this.token = token;
        this.namespace = namespace;
        this.caCert = caCert;
        this.insecureSkipTlsVerify = insecureSkipTlsVerify;
    }

    public static KubeConfig load(Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
            Object loaded = yaml.load(in);
            if (!(loaded instanceof Map<?, ?> root)) {
                throw new IllegalStateException("kubeconfig is empty: " + path);
            }
            String current = str(root.get("current-context"));
            Map<String, Object> context = named(root.get("contexts"), current, "context");
            String clusterName = str(context.get("cluster"));
            String userName = str(context.get("user"));
            String namespace = str(context.get("namespace"));
            Map<String, Object> cluster = named(root.get("clusters"), clusterName, "cluster");
            Map<String, Object> user = named(root.get("users"), userName, "user");
            String server = str(cluster.get("server"));
            String token = str(user.get("token"));
            boolean insecure = Boolean.TRUE.equals(cluster.get("insecure-skip-tls-verify"));
            byte[] ca = caBytes(cluster, path.getParent());
            return new KubeConfig(server, token, namespace == null || namespace.isBlank() ? "default" : namespace,
                    ca, insecure);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read kubeconfig " + path, e);
        }
    }

    public static KubeConfig inCluster() {
        try {
            String host = System.getenv("KUBERNETES_SERVICE_HOST");
            String port = System.getenv().getOrDefault("KUBERNETES_SERVICE_PORT", "443");
            if (host == null || host.isBlank()) {
                return null;
            }
            Path tokenPath = Path.of("/var/run/secrets/kubernetes.io/serviceaccount/token");
            Path caPath = Path.of("/var/run/secrets/kubernetes.io/serviceaccount/ca.crt");
            Path nsPath = Path.of("/var/run/secrets/kubernetes.io/serviceaccount/namespace");
            if (!Files.exists(tokenPath)) {
                return null;
            }
            String token = Files.readString(tokenPath, StandardCharsets.UTF_8).trim();
            String namespace = Files.exists(nsPath) ? Files.readString(nsPath, StandardCharsets.UTF_8).trim() : "default";
            byte[] ca = Files.exists(caPath) ? Files.readAllBytes(caPath) : null;
            return new KubeConfig("https://" + host + ":" + port, token, namespace, ca, false);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load in-cluster Kubernetes credentials", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> named(Object list, String name, String field) {
        if (!(list instanceof List<?> items) || name == null) {
            return Map.of();
        }
        for (Object item : items) {
            if (item instanceof Map<?, ?> map && name.equals(String.valueOf(map.get("name")))) {
                Object nested = map.get(field);
                if (nested instanceof Map<?, ?> nestedMap) {
                    return (Map<String, Object>) nestedMap;
                }
            }
        }
        return Map.of();
    }

    private static byte[] caBytes(Map<String, Object> cluster, Path base) throws Exception {
        String data = str(cluster.get("certificate-authority-data"));
        if (data != null && !data.isBlank()) {
            return Base64.getDecoder().decode(data);
        }
        String file = str(cluster.get("certificate-authority"));
        if (file != null && !file.isBlank()) {
            Path path = Path.of(file);
            if (!path.isAbsolute() && base != null) {
                path = base.resolve(path);
            }
            return Files.readAllBytes(path);
        }
        return null;
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
