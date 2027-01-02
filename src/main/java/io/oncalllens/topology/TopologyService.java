package io.oncalllens.topology;

import io.oncalllens.change.ChangeModels.TraceDetail;
import io.oncalllens.change.ChangeModels.TraceSummary;
import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.topology.TopologyModels.Edge;
import io.oncalllens.topology.TopologyModels.Graph;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.databind.JsonNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class TopologyService implements AutoCloseable {
    private final AppConfig config;
    private final ChangeRegistry changes;
    private final JsonHttp http;
    private final TopologyStore store;
    private final Map<String, String> aliases = new LinkedHashMap<>();
    private final List<Map<String, Object>> conflictLog = new ArrayList<>();

    public TopologyService(AppConfig config, ChangeRegistry changes, JsonHttp http) {
        this.config = config;
        this.changes = changes;
        this.http = http;
        this.store = new TopologyStore(config);
        if (config.demo) {
            seedDemo();
        }
    }

    public synchronized Graph refresh(Instant at) {
        Instant when = at == null ? Instant.now() : at;
        if (config.demo) {
            seedDemo();
        } else {
            fromTraces(when);
            fromKubernetes(when);
            fromCmdb(when);
        }
        fromOverrides(when);
        resolveConflicts(when);
        return snapshot(null, when);
    }

    public Graph snapshot(String service, Instant at) {
        Instant when = at == null ? Instant.now() : at;
        List<Edge> edges = collapse(store.edgesAt(when));
        if (edges.isEmpty() && at == null) {
            refresh(when);
            edges = collapse(store.edgesAt(when));
        }
        Set<String> services = new LinkedHashSet<>();
        List<Edge> filtered = new ArrayList<>();
        String focus = service == null ? "" : canonical(service, when);
        for (Edge edge : edges) {
            if ("rename".equals(edge.kind())) {
                continue;
            }
            if (focus.isBlank()
                    || focus.equalsIgnoreCase(edge.from()) || focus.equalsIgnoreCase(edge.to())
                    || connected(edges, focus, edge.from()) || connected(edges, focus, edge.to())) {
                filtered.add(edge);
                services.add(edge.from());
                services.add(edge.to());
            }
        }
        if (service != null && !service.isBlank()) {
            services.add(service);
        }
        filtered = preferLatestK8s(filtered);
        return new Graph(List.copyOf(services), filtered, when);
    }

    private static List<Edge> preferLatestK8s(List<Edge> edges) {
        // One refresh stamps all its edges with the same instant, and one ingress can route to many services.
        Map<String, List<Edge>> latest = new LinkedHashMap<>();
        List<Edge> kept = new ArrayList<>();
        for (Edge edge : edges) {
            if (!"k8s".equals(edge.kind()) && !"ingress".equals(edge.kind())) {
                kept.add(edge);
                continue;
            }
            String key = edge.from() + ":" + edge.kind();
            List<Edge> group = latest.computeIfAbsent(key, ignored -> new ArrayList<>());
            if (!group.isEmpty() && edge.observedAt().isAfter(group.getFirst().observedAt())) {
                group.clear();
            }
            if (group.isEmpty() || edge.observedAt().equals(group.getFirst().observedAt())) {
                group.add(edge);
            }
        }
        latest.values().forEach(kept::addAll);
        return kept;
    }

    public List<String> upstream(String service, Instant at) {
        return walk(service, at, true);
    }

    public List<String> downstream(String service, Instant at) {
        return walk(service, at, false);
    }

    public List<String> blastRadius(String service, Instant at) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (service != null && !service.isBlank()) {
            out.add(canonical(service, at));
        }
        // Dependents are callers: an outage spreads to services that rely on this one.
        out.addAll(upstream(service, at));
        return List.copyOf(out);
    }

    public void record(Edge edge) {
        store.record(edge);
    }

    public void rename(String previous, String current, Instant at) {
        if (previous == null || current == null || previous.isBlank() || current.isBlank()) {
            return;
        }
        aliases.put(previous.toLowerCase(java.util.Locale.ROOT), current);
        store.record(new Edge(previous, current, "rename", "alias", at == null ? Instant.now() : at));
    }

    public List<Map<String, Object>> conflicts(Instant at) {
        return List.copyOf(conflictLog);
    }

    public Graph snapshotFor(String service, Instant at, java.util.Set<String> teams, boolean admin) {
        Graph graph = snapshot(service, at);
        if (admin || teams == null || teams.contains("*")) {
            return graph;
        }
        List<Edge> visible = new ArrayList<>();
        LinkedHashSet<String> services = new LinkedHashSet<>();
        for (Edge edge : graph.edges()) {
            if (visibleService(edge.from(), teams) && visibleService(edge.to(), teams)) {
                visible.add(edge);
                services.add(edge.from());
                services.add(edge.to());
            }
        }
        if (service != null && visibleService(service, teams)) {
            services.add(service);
        }
        return new Graph(List.copyOf(services), visible, graph.at());
    }

    public boolean isUpstream(String candidate, String service, Instant at) {
        return upstream(service, at).stream().anyMatch(item -> item.equalsIgnoreCase(candidate));
    }

    private List<String> walk(String service, Instant at, boolean reverse) {
        if (service == null || service.isBlank()) {
            return List.of();
        }
        String start = canonical(service, at);
        List<Edge> edges = snapshot(null, at).edges();
        Map<String, List<String>> adj = new LinkedHashMap<>();
        for (Edge edge : edges) {
            String from = reverse ? edge.to() : edge.from();
            String to = reverse ? edge.from() : edge.to();
            adj.computeIfAbsent(from, key -> new ArrayList<>()).add(to);
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        ArrayDeque<String> queue = new ArrayDeque<>();
        queue.add(start);
        LinkedHashSet<String> visiting = new LinkedHashSet<>();
        visiting.add(start);
        while (!queue.isEmpty()) {
            String current = queue.removeFirst();
            for (String next : adj.getOrDefault(current, List.of())) {
                if (next.equalsIgnoreCase(start) || visiting.contains(next)) {
                    continue;
                }
                if (seen.add(next)) {
                    visiting.add(next);
                    queue.add(next);
                }
            }
        }
        return List.copyOf(seen);
    }

    private boolean connected(List<Edge> edges, String start, String target) {
        if (start.equalsIgnoreCase(target)) {
            return true;
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        ArrayDeque<String> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            String current = queue.removeFirst();
            for (Edge edge : edges) {
                String next = null;
                if (edge.from().equalsIgnoreCase(current)) {
                    next = edge.to();
                } else if (edge.to().equalsIgnoreCase(current)) {
                    next = edge.from();
                }
                if (next != null && seen.add(next)) {
                    if (next.equalsIgnoreCase(target)) {
                        return true;
                    }
                    queue.add(next);
                }
            }
        }
        return false;
    }

    private List<Edge> collapse(List<Edge> edges) {
        Map<String, Edge> chosen = new LinkedHashMap<>();
        for (Edge edge : edges) {
            String key = edge.from() + "->" + edge.to() + ":" + edge.kind();
            Edge previous = chosen.get(key);
            chosen.put(key, previous == null ? edge : prefer(previous, edge));
        }
        // If YAML names the same pair, drop lower-ranked sources for that pair.
        Map<String, Edge> byPair = new LinkedHashMap<>();
        for (Edge edge : chosen.values()) {
            String pair = edge.from() + "->" + edge.to();
            Edge previous = byPair.get(pair);
            byPair.put(pair, previous == null ? edge : prefer(previous, edge));
        }
        return new ArrayList<>(byPair.values());
    }

    private void seedDemo() {
        Instant at = Instant.parse("2026-01-01T00:00:00Z");
        store.record(new Edge("ingress", "checkout-api", "ingress", "demo", at));
        store.record(new Edge("checkout-api", "payments-api", "trace", "demo", at));
        store.record(new Edge("checkout-api", "redis", "trace", "demo", at));
        store.record(new Edge("payments-api", "postgres", "cmdb", "demo", at));
        store.record(new Edge("storefront", "checkout-api", "k8s", "demo", at));
    }

    private void fromTraces(Instant at) {
        if (changes == null) {
            return;
        }
        List<String> errors = new ArrayList<>();
        Instant since = at.minusSeconds(Math.max(30, config.topology.lookbackMinutes) * 60L);
        for (TraceSummary summary : changes.traces(null, null, since, at, 20, errors)) {
            changes.trace(summary.traceId(), errors).ifPresent(detail -> edgesFromTrace(detail, at));
        }
    }

    public void edgesFromTrace(TraceDetail detail, Instant at) {
        Map<String, String> serviceBySpan = new LinkedHashMap<>();
        Map<String, String> parentBySpan = new LinkedHashMap<>();
        for (Map<String, Object> span : detail.spans()) {
            String id = str(span.get("spanId"));
            String service = first(str(span.get("service")), str(span.get("serviceName")));
            if (!id.isBlank() && !service.isBlank()) {
                serviceBySpan.put(id, service);
            }
            String parent = first(str(span.get("parentSpanId")), str(span.get("parentId")));
            if (!id.isBlank() && !parent.isBlank()) {
                parentBySpan.put(id, parent);
            }
        }
        for (Map.Entry<String, String> entry : parentBySpan.entrySet()) {
            String child = serviceBySpan.get(entry.getKey());
            String parent = serviceBySpan.get(entry.getValue());
            if (child != null && parent != null && !child.equals(parent)) {
                store.record(new Edge(parent, child, "trace", detail.source(), at));
            }
        }
    }

    private void fromKubernetes(Instant at) {
        if (http == null || !AppConfig.notBlank(config.kubernetes.token) && !AppConfig.notBlank(config.kubernetes.kubeconfig)) {
            return;
        }
        try {
            var kube = io.oncalllens.change.KubernetesChangeSource.resolve(config.kubernetes);
            if (kube == null || kube.server == null) {
                return;
            }
            String ns = AppConfig.notBlank(config.kubernetes.namespace) ? config.kubernetes.namespace
                    : (kube.namespace == null || kube.namespace.isBlank() ? "default" : kube.namespace);
            Map<String, String> headers = Map.of("Authorization", "Bearer " + kube.token, "Accept", "application/json");
            String server = ConnectorSupport.trimSlash(kube.server);
            JsonNode services = http.get(server + "/api/v1/namespaces/" + JsonHttp.enc(ns) + "/services", headers);
            JsonNode deployments = http.get(server + "/apis/apps/v1/namespaces/" + JsonHttp.enc(ns) + "/deployments", headers);
            JsonNode ingresses = http.get(server + "/apis/networking.k8s.io/v1/namespaces/" + JsonHttp.enc(ns) + "/ingresses", headers);
            Map<String, String> deployByLabel = new LinkedHashMap<>();
            for (JsonNode deploy : Jsons.array(deployments, "items")) {
                String name = Jsons.text(deploy.path("metadata"), "name");
                JsonNode labels = deploy.path("spec").path("template").path("metadata").path("labels");
                labels.properties().forEach(entry -> deployByLabel.put(entry.getKey() + "=" + entry.getValue().asString(""), name));
            }
            for (JsonNode svc : Jsons.array(services, "items")) {
                String svcName = Jsons.text(svc.path("metadata"), "name");
                JsonNode selector = svc.path("spec").path("selector");
                selector.properties().forEach(entry -> {
                    String deploy = deployByLabel.get(entry.getKey() + "=" + entry.getValue().asString(""));
                    if (deploy != null) {
                        store.record(new Edge(svcName, deploy, "k8s", "kubernetes", at));
                    }
                });
            }
            for (JsonNode ingress : Jsons.array(ingresses, "items")) {
                String ingressName = Jsons.text(ingress.path("metadata"), "name");
                for (JsonNode rule : Jsons.array(ingress.path("spec"), "rules")) {
                    for (JsonNode path : Jsons.array(rule.path("http"), "paths")) {
                        String backend = Jsons.text(path.path("backend").path("service"), "name");
                        if (!backend.isBlank()) {
                            store.record(new Edge(ingressName, backend, "ingress", "kubernetes", at));
                        }
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // Topology refresh must not fail the investigation when Kubernetes is unavailable.
        }
    }

    private void fromCmdb(Instant at) {
        if (http == null || !config.servicenow.enabled()) {
            return;
        }
        try {
            String base = ConnectorSupport.trimSlash(config.servicenow.resolvedUrl());
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Accept", "application/json");
            if (AppConfig.notBlank(config.servicenow.token)) {
                headers.put("Authorization", "Bearer " + config.servicenow.token);
            } else {
                headers.put("Authorization", JsonHttp.basic(config.servicenow.user, config.servicenow.password));
            }
            JsonNode root = http.get(base + "/api/now/table/cmdb_rel_ci?sysparm_limit=200&sysparm_fields=parent,child,type", headers);
            for (JsonNode row : Jsons.array(root, "result")) {
                String parent = display(row.get("parent"));
                String child = display(row.get("child"));
                if (!parent.isBlank() && !child.isBlank()) {
                    store.record(new Edge(parent, child, "cmdb", "servicenow", at));
                }
            }
        } catch (RuntimeException ignored) {
            // CMDB is optional.
        }
    }

    @SuppressWarnings("unchecked")
    private void fromOverrides(Instant at) {
        if (!AppConfig.notBlank(config.topology.overrides)) {
            return;
        }
        try {
            Path path = Path.of(config.topology.overrides);
            if (!Files.exists(path)) {
                return;
            }
            Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
            Object loaded = yaml.load(Files.readString(path));
            if (!(loaded instanceof Map<?, ?> root) || !(root.get("edges") instanceof List<?> edges)) {
                return;
            }
            for (Object item : edges) {
                if (item instanceof Map<?, ?> edge) {
                    store.record(new Edge(String.valueOf(edge.get("from")), String.valueOf(edge.get("to")),
                            edge.get("kind") == null ? "manual" : String.valueOf(edge.get("kind")),
                            "yaml", at));
                }
            }
        } catch (Exception ignored) {
            // Bad override files are ignored so a typo cannot stop investigations.
        }
    }

    private void resolveConflicts(Instant at) {
        conflictLog.clear();
        Map<String, Edge> chosen = new LinkedHashMap<>();
        for (Edge edge : store.edgesAt(at)) {
            String key = edge.from() + "->" + edge.to();
            Edge previous = chosen.get(key);
            if (previous == null) {
                chosen.put(key, edge);
                continue;
            }
            if (!previous.source().equals(edge.source()) && !previous.to().equals(edge.to())) {
                // same endpoints already keyed
            }
            Edge winner = prefer(previous, edge);
            Edge loser = winner == previous ? edge : previous;
            if (!winner.source().equals(loser.source())) {
                conflictLog.add(Map.of(
                        "from", edge.from(),
                        "to", edge.to(),
                        "kept", winner.source(),
                        "rejected", loser.source(),
                        "reason", "manual YAML wins, then traces, then Kubernetes, then CMDB"));
            }
            chosen.put(key, winner);
        }
        // Disagreeing direction or endpoint pairs from CMDB vs traces.
        Map<String, Edge> byEndpoints = new LinkedHashMap<>();
        for (Edge edge : store.edgesAt(at)) {
            String undirected = edge.from().compareTo(edge.to()) < 0
                    ? edge.from() + "|" + edge.to() : edge.to() + "|" + edge.from();
            Edge previous = byEndpoints.get(undirected);
            if (previous != null && (!previous.from().equals(edge.from()) || !previous.source().equals(edge.source()))) {
                Edge winner = prefer(previous, edge);
                conflictLog.add(Map.of(
                        "from", winner.from(),
                        "to", winner.to(),
                        "kept", winner.source(),
                        "rejected", winner == previous ? edge.source() : previous.source(),
                        "reason", "sources disagreed; kept " + winner.source()));
            }
            byEndpoints.put(undirected, previous == null ? edge : prefer(previous, edge));
        }
    }

    private static Edge prefer(Edge left, Edge right) {
        return rank(left.source()) <= rank(right.source()) ? left : right;
    }

    private static int rank(String source) {
        if (source == null) {
            return 9;
        }
        return switch (source) {
            case "yaml" -> 0;
            case "trace", "tempo", "jaeger", "demo" -> 1;
            case "kubernetes" -> 2;
            case "servicenow", "cmdb" -> 3;
            default -> 4;
        };
    }

    private String canonical(String service, Instant at) {
        if (service == null) {
            return "";
        }
        String current = aliases.getOrDefault(service.toLowerCase(java.util.Locale.ROOT), service);
        for (Edge edge : store.edgesAt(at == null ? Instant.now() : at)) {
            if ("rename".equals(edge.kind()) && edge.from().equalsIgnoreCase(service)) {
                current = edge.to();
            }
        }
        return current;
    }

    private boolean visibleService(String service, java.util.Set<String> teams) {
        if (config.topology.serviceTeams == null || config.topology.serviceTeams.isEmpty()) {
            return true;
        }
        String team = config.topology.serviceTeams.get(service);
        return team == null || team.isBlank() || teams.contains(team);
    }

    private static String display(JsonNode node) {
        if (node == null || node.isNull()) {
            return "";
        }
        if (node.isObject()) {
            return first(Jsons.text(node, "display_value"), Jsons.text(node, "value"));
        }
        return node.asString("");
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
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
    public void close() {
        store.close();
    }
}
