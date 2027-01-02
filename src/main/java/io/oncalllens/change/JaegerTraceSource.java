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

public final class JaegerTraceSource implements TraceSource {
    private final AppConfig.Jaeger config;
    private final JsonHttp http;

    public JaegerTraceSource(AppConfig.Jaeger config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String name() { return "jaeger"; }
    @Override public String type() { return "jaeger"; }
    @Override public boolean enabled() { return AppConfig.notBlank(config.url); }

    @Override
    public List<TraceSummary> search(String service, String query, Instant since, Instant until, int limit) {
        String svc = AppConfig.notBlank(service) ? service : query;
        if (!AppConfig.notBlank(svc)) {
            return List.of();
        }
        String url = base() + "/api/traces?service=" + JsonHttp.enc(svc) + "&limit=" + (limit <= 0 ? 20 : limit);
        if (since != null) {
            url += "&start=" + (since.toEpochMilli() * 1000);
        }
        if (until != null) {
            url += "&end=" + (until.toEpochMilli() * 1000);
        }
        JsonNode root = http.get(url, headers());
        List<TraceSummary> out = new ArrayList<>();
        for (JsonNode trace : Jsons.array(root, "data")) {
            JsonNode spans = trace.path("spans");
            JsonNode first = spans.isArray() && spans.size() > 0 ? spans.get(0) : null;
            Instant started = first == null ? null : ChangeSupport.parseTime(
                    first.get("startTime") == null ? null : first.get("startTime").asDouble());
            long durationMs = first == null ? 0 : first.path("duration").asLong(0) / 1000;
            boolean error = false;
            if (spans.isArray()) {
                for (JsonNode span : spans) {
                    for (JsonNode tag : Jsons.array(span, "tags")) {
                        if ("error".equals(Jsons.text(tag, "key")) && tag.path("value").asBoolean(false)) {
                            error = true;
                        }
                    }
                }
            }
            String id = Jsons.text(trace, "traceID");
            out.add(new TraceSummary(id, name(), svc, first == null ? "" : Jsons.text(first, "operationName"),
                    started, durationMs, error, id));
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
        for (JsonNode trace : Jsons.array(root, "data")) {
            for (JsonNode span : Jsons.array(trace, "spans")) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("spanId", Jsons.text(span, "spanID"));
                item.put("name", Jsons.text(span, "operationName"));
                item.put("durationUs", span.path("duration").asLong(0));
                String parent = "";
                for (JsonNode ref : Jsons.array(span, "references")) {
                    if ("CHILD_OF".equals(Jsons.text(ref, "refType"))) {
                        parent = Jsons.text(ref, "spanID");
                    }
                }
                item.put("parentSpanId", parent);
                String processId = Jsons.text(span, "processID");
                item.put("service", Jsons.text(trace.path("processes").path(processId), "serviceName"));
                spans.add(item);
            }
        }
        return Optional.of(new TraceDetail(traceId, name(), spans, traceId));
    }

    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        if (AppConfig.notBlank(config.token)) {
            headers.put("Authorization", "Bearer " + config.token);
        }
        return headers;
    }

    private String base() {
        return ConnectorSupport.trimSlash(config.url);
    }

    @Override
    public void probe() {
        http.get(base() + "/api/services", headers());
    }
}
