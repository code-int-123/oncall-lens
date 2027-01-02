package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class KubernetesChangeSource implements ChangeSource {
    private final AppConfig.Kubernetes config;
    private final JsonHttp http;
    private final String server;
    private final String token;
    private final String namespace;

    public KubernetesChangeSource(AppConfig.Kubernetes config, JsonHttp http) {
        this.config = config;
        this.http = http;
        KubeConfig kube = null;
        try {
            kube = resolve(config);
        } catch (RuntimeException ignored) {
            kube = null;
        }
        this.server = kube == null ? "" : ConnectorSupport.trimSlash(kube.server);
        this.token = kube == null || kube.token == null ? "" : kube.token;
        this.namespace = AppConfig.notBlank(config.namespace) ? config.namespace
                : (kube == null || kube.namespace == null || kube.namespace.isBlank() ? "default" : kube.namespace);
    }

    @Override public String name() { return "kubernetes"; }
    @Override public String type() { return "kubernetes"; }
    @Override public boolean enabled() { return AppConfig.notBlank(server) && AppConfig.notBlank(token); }

    @Override
    public List<ChangeRecord> changes(String service, Instant since, Instant until) {
        List<ChangeRecord> out = new ArrayList<>();
        add(out, () -> events(service, since, until));
        add(out, () -> deployments(service, since, until));
        add(out, () -> replicaSets(service, since, until));
        add(out, () -> podRestarts(service, since, until));
        return out;
    }

    private static void add(List<ChangeRecord> out, java.util.function.Supplier<List<ChangeRecord>> load) {
        try {
            out.addAll(load.get());
        } catch (RuntimeException ignored) {
            // A denied or unavailable resource must not hide the resources this token can read.
        }
    }

    private List<ChangeRecord> events(String service, Instant since, Instant until) {
        JsonNode root = http.get(server + "/api/v1/namespaces/" + JsonHttp.enc(namespace) + "/events", headers());
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode item : Jsons.array(root, "items")) {
            String involved = Jsons.text(item.path("involvedObject"), "name");
            String message = Jsons.text(item, "message");
            if (!matches(service, involved, message, Jsons.text(item, "reason"))) {
                continue;
            }
            Instant at = ConnectorSupport.parseInstant(first(Jsons.text(item, "lastTimestamp"),
                    Jsons.text(item.path("metadata"), "creationTimestamp")));
            if (!inWindow(at, since, until)) {
                continue;
            }
            out.add(new ChangeRecord(Jsons.text(item.path("metadata"), "name"), name(), serviceOr(service, involved),
                    "k8s_event", Jsons.text(item, "reason") + ": " + message, at,
                    Jsons.text(item.path("source"), "component"), involved));
        }
        return out;
    }

    private List<ChangeRecord> deployments(String service, Instant since, Instant until) {
        JsonNode root = http.get(server + "/apis/apps/v1/namespaces/" + JsonHttp.enc(namespace) + "/deployments", headers());
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode item : Jsons.array(root, "items")) {
            String name = Jsons.text(item.path("metadata"), "name");
            if (!matches(service, name, labels(item))) {
                continue;
            }
            Instant at = ConnectorSupport.parseInstant(first(
                    Jsons.text(item.path("metadata"), "creationTimestamp"),
                    Jsons.text(item.path("status"), "observedGeneration")));
            JsonNode conditions = item.path("status").path("conditions");
            if (conditions.isArray()) {
                for (JsonNode condition : conditions) {
                    Instant updated = ConnectorSupport.parseInstant(Jsons.text(condition, "lastUpdateTime"));
                    if (updated != null && (at == null || updated.isAfter(at))) {
                        at = updated;
                    }
                }
            }
            if (!inWindow(at, since, until)) {
                continue;
            }
            String image = image(item);
            out.add(new ChangeRecord(name, name(), serviceOr(service, name), "deployment",
                    "Deployment " + name + " replicas=" + item.path("status").path("readyReplicas").asInt(0)
                            + "/" + item.path("spec").path("replicas").asInt(0)
                            + (image.isBlank() ? "" : " image " + image),
                    at, "kubernetes", name));
        }
        return out;
    }

    private List<ChangeRecord> replicaSets(String service, Instant since, Instant until) {
        JsonNode root = http.get(server + "/apis/apps/v1/namespaces/" + JsonHttp.enc(namespace) + "/replicasets", headers());
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode item : Jsons.array(root, "items")) {
            String rsName = Jsons.text(item.path("metadata"), "name");
            String deploy = owner(item);
            if (!matches(service, rsName, deploy, labels(item))) {
                continue;
            }
            Instant at = ConnectorSupport.parseInstant(Jsons.text(item.path("metadata"), "creationTimestamp"));
            if (!inWindow(at, since, until)) {
                continue;
            }
            String revision = Jsons.text(item.path("metadata").path("annotations"), "deployment.kubernetes.io/revision");
            String image = image(item);
            out.add(new ChangeRecord(rsName, name(), serviceOr(service, deploy), "rollout",
                    "ReplicaSet " + rsName + " revision " + (revision.isBlank() ? "unknown" : revision)
                            + (image.isBlank() ? "" : " image " + image),
                    at, "kubernetes", deploy));
        }
        return out;
    }

    private List<ChangeRecord> podRestarts(String service, Instant since, Instant until) {
        JsonNode root = http.get(server + "/api/v1/namespaces/" + JsonHttp.enc(namespace) + "/pods", headers());
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode item : Jsons.array(root, "items")) {
            String pod = Jsons.text(item.path("metadata"), "name");
            if (!matches(service, pod, labels(item))) {
                continue;
            }
            for (JsonNode status : Jsons.array(item.path("status"), "containerStatuses")) {
                int restarts = status.path("restartCount").asInt(0);
                String reason = Jsons.text(status.path("lastState").path("terminated"), "reason");
                if (restarts <= 0 && reason.isBlank()) {
                    continue;
                }
                Instant at = ConnectorSupport.parseInstant(first(
                        Jsons.text(status.path("lastState").path("terminated"), "finishedAt"),
                        Jsons.text(item.path("metadata"), "creationTimestamp")));
                if (!inWindow(at, since, until)) {
                    continue;
                }
                String kind = "OOMKilled".equalsIgnoreCase(reason) ? "oomkill" : "pod_restart";
                out.add(new ChangeRecord(pod + "/" + Jsons.text(status, "name"), name(), serviceOr(service, pod), kind,
                        "Pod " + pod + " container " + Jsons.text(status, "name") + " restarts=" + restarts
                                + (reason.isBlank() ? "" : " lastState=" + reason),
                        at, "kubelet", pod));
            }
        }
        return out;
    }

    private Map<String, String> headers() {
        return Map.of("Authorization", "Bearer " + token, "Accept", "application/json");
    }

    public static KubeConfig resolve(AppConfig.Kubernetes config) {
        if (AppConfig.notBlank(config.server) && AppConfig.notBlank(config.token)) {
            return new KubeConfig(config.server, config.token,
                    AppConfig.notBlank(config.namespace) ? config.namespace : "default", null, config.insecureSkipTlsVerify);
        }
        if (AppConfig.notBlank(config.kubeconfig)) {
            return KubeConfig.load(java.nio.file.Path.of(config.kubeconfig));
        }
        String env = System.getenv("KUBECONFIG");
        if (env != null && !env.isBlank() && java.nio.file.Files.exists(java.nio.file.Path.of(env.split(":")[0]))) {
            return KubeConfig.load(java.nio.file.Path.of(env.split(":")[0]));
        }
        java.nio.file.Path home = java.nio.file.Path.of(System.getProperty("user.home"), ".kube", "config");
        if (java.nio.file.Files.exists(home)) {
            return KubeConfig.load(home);
        }
        return KubeConfig.inCluster();
    }

    private static boolean matches(String service, String... values) {
        if (service == null || service.isBlank()) {
            return true;
        }
        String needle = service.toLowerCase(Locale.ROOT);
        for (String value : values) {
            if (value != null && value.toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static boolean inWindow(Instant at, Instant since, Instant until) {
        if (at == null) {
            return true;
        }
        if (since != null && at.isBefore(since)) {
            return false;
        }
        return until == null || !at.isAfter(until);
    }

    private static String owner(JsonNode item) {
        for (JsonNode owner : Jsons.array(item.path("metadata"), "ownerReferences")) {
            if ("Deployment".equals(Jsons.text(owner, "kind"))) {
                return Jsons.text(owner, "name");
            }
        }
        return Jsons.text(item.path("metadata"), "name");
    }

    private static String labels(JsonNode item) {
        return item.path("metadata").path("labels").toString();
    }

    private static String image(JsonNode item) {
        for (JsonNode container : Jsons.array(item.path("spec").path("template").path("spec"), "containers")) {
            String image = Jsons.text(container, "image");
            if (!image.isBlank()) {
                return image;
            }
        }
        return "";
    }

    private static String serviceOr(String service, String fallback) {
        return service == null || service.isBlank() ? fallback : service;
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    @Override
    public void probe() {
        String ns = JsonHttp.enc(namespace);
        for (String path : List.of("/api/v1/namespaces/" + ns + "/events", "/apis/apps/v1/namespaces/" + ns + "/deployments",
                "/apis/apps/v1/namespaces/" + ns + "/replicasets", "/api/v1/namespaces/" + ns + "/pods")) {
            http.get(server + path + "?limit=1", headers());
        }
    }
}
