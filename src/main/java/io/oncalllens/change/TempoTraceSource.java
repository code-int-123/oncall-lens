package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.TraceDetail;
import io.oncalllens.change.ChangeModels.TraceSummary;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class TempoTraceSource implements TraceSource {
    private final AppConfig.Tempo config;
    private final JsonHttp http;

    public TempoTraceSource(AppConfig.Tempo config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String name() { return "tempo"; }
    @Override public String type() { return "tempo"; }
    @Override public boolean enabled() { return AppConfig.notBlank(config.url); }

    @Override
    public List<TraceSummary> search(String service, String query, Instant since, Instant until, int limit) {
        String traceql = AppConfig.notBlank(query) ? query
                : (service == null || service.isBlank() ? "{}" : "{ resource.service.name=\"" + service.replace("\"", "") + "\" }");
        String url = base() + "/api/search?q=" + JsonHttp.enc(traceql) + "&limit=" + (limit <= 0 ? 20 : limit);
        if (since != null) {
            url += "&start=" + since.getEpochSecond();
        }
        if (until != null) {
            url += "&end=" + until.getEpochSecond();
        }
        Map<String, TraceSummary> merged = new LinkedHashMap<>();
        collect(http.get(url, headers()), service, since, until, merged);
        if (since != null || until != null) {
            // Tempo time-bounded search skips ingesters after query_ingesters_until
            // (default 30m) and only sees backend blocks after blocklist_poll
            // (default 5m). An unbounded search still returns those traces; the
            // window filter below drops anything outside the caller's range.
            String recent = base() + "/api/search?q=" + JsonHttp.enc(traceql) + "&limit=" + (limit <= 0 ? 20 : limit);
            collect(http.get(recent, headers()), service, since, until, merged);
        }
        List<TraceSummary> out = new ArrayList<>(merged.values());
        int cap = limit <= 0 ? 20 : limit;
        return out.size() <= cap ? out : out.subList(0, cap);
    }

    private void collect(JsonNode root, String service, Instant since, Instant until, Map<String, TraceSummary> out) {
        for (JsonNode trace : Jsons.array(root, "traces")) {
            Instant started = ChangeSupport.parseTime(trace.get("startTimeUnixNano") == null
                    ? Jsons.text(trace, "startTimeUnixNano")
                    : trace.get("startTimeUnixNano").isNumber()
                    ? trace.get("startTimeUnixNano").asDouble()
                    : Jsons.text(trace, "startTimeUnixNano"));
            if (!ChangeSupport.inWindow(started, since, until)) {
                continue;
            }
            String id = Jsons.text(trace, "traceID", Jsons.text(trace, "traceId"));
            if (id.isBlank() || out.containsKey(id)) {
                continue;
            }
            out.put(id, new TraceSummary(id, name(),
                    Jsons.text(trace, "rootServiceName", service == null ? "" : service),
                    Jsons.text(trace, "rootTraceName"),
                    started,
                    trace.path("durationMs").asLong(0),
                    trace.path("error").asBoolean(false) || Jsons.text(trace, "rootTraceName").toLowerCase().contains("error"),
                    id));
        }
    }

    @Override
    public Optional<TraceDetail> get(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            return Optional.empty();
        }
        JsonNode root = http.get(base() + "/api/traces/" + JsonHttp.enc(traceId), headers());
        List<Map<String, Object>> spans = new ArrayList<>();
        collectSpans(root, spans);
        return Optional.of(new TraceDetail(traceId, name(), spans, traceId));
    }

    private void collectSpans(JsonNode node, List<Map<String, Object>> spans) {
        if (node == null) {
            return;
        }
        if (node.isArray()) {
            node.forEach(child -> collectSpans(child, spans));
            return;
        }
        if (node.has("spanId") || node.has("spanID") || node.has("name")) {
            Map<String, Object> span = new LinkedHashMap<>();
            span.put("spanId", ChangeSupport.first(Jsons.text(node, "spanId"), Jsons.text(node, "spanID")));
            span.put("parentSpanId", ChangeSupport.first(Jsons.text(node, "parentSpanId"), Jsons.text(node, "parentSpanID")));
            span.put("name", Jsons.text(node, "name"));
            span.put("kind", Jsons.text(node, "kind"));
            span.put("service", serviceName(node));
            spans.add(span);
        }
        node.properties().forEach(entry -> collectSpans(entry.getValue(), spans));
    }

    private static String serviceName(JsonNode node) {
        String direct = ChangeSupport.first(Jsons.text(node, "serviceName"), Jsons.text(node, "service"));
        if (!direct.isBlank()) {
            return direct;
        }
        for (JsonNode attr : Jsons.array(node, "attributes")) {
            if ("service.name".equals(Jsons.text(attr, "key"))) {
                return Jsons.text(attr.path("value"), "stringValue", Jsons.text(attr, "value"));
            }
        }
        JsonNode resource = node.path("resource");
        for (JsonNode attr : Jsons.array(resource, "attributes")) {
            if ("service.name".equals(Jsons.text(attr, "key"))) {
                return Jsons.text(attr.path("value"), "stringValue", Jsons.text(attr, "value"));
            }
        }
        return "";
    }

    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        if (AppConfig.notBlank(config.token)) {
            headers.put("Authorization", "Bearer " + config.token);
        }
        if (AppConfig.notBlank(config.tenant)) {
            headers.put(AppConfig.notBlank(config.tenantHeader) ? config.tenantHeader : "X-Scope-OrgID", config.tenant);
        }
        return headers;
    }

    private String base() {
        return ConnectorSupport.trimSlash(config.url);
    }

    @Override
    public void probe() {
        http.get(base() + "/api/search?limit=1&q=" + JsonHttp.enc("{}"), headers());
    }
}
