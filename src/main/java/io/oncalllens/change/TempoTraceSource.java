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
        JsonNode root = http.get(url, headers());
        List<TraceSummary> out = new ArrayList<>();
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
            out.add(new TraceSummary(id, name(),
                    Jsons.text(trace, "rootServiceName", service == null ? "" : service),
                    Jsons.text(trace, "rootTraceName"),
                    started,
                    trace.path("durationMs").asLong(0),
                    trace.path("error").asBoolean(false) || Jsons.text(trace, "rootTraceName").toLowerCase().contains("error"),
                    id));
        }
        return out;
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
            span.put("name", Jsons.text(node, "name"));
            span.put("kind", Jsons.text(node, "kind"));
            spans.add(span);
        }
        node.properties().forEach(entry -> collectSpans(entry.getValue(), spans));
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
}
