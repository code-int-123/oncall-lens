package io.oncalllens.connector.datadog;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.MetricPoint;
import io.oncalllens.connector.api.model.MetricSnapshot;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class DatadogConnector implements OpsConnector {
    private final AppConfig.Datadog config;
    private final JsonHttp http;

    public DatadogConnector(AppConfig.Datadog config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String id() { return "datadog"; }
    @Override public String displayName() { return "Datadog"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() {
        return EnumSet.of(Capability.ALERTS, Capability.ERRORS, Capability.LOGS, Capability.METRICS, Capability.CHANGES);
    }

    private Map<String, String> headers() {
        return Map.of("DD-API-KEY", config.apiKey, "DD-APPLICATION-KEY", config.appKey);
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        List<Alert> alerts = new ArrayList<>();
        for (int page = 0; page < 5; page++) {
            JsonNode root = http.get(config.apiBase() + "/api/v1/monitor?monitor_tags=*&group_states=alert,warn&page="
                    + page + "&page_size=100", headers());
            Iterable<JsonNode> nodes = root.isArray() ? root : Jsons.array(root, "monitors");
            int count = 0;
            for (JsonNode node : nodes) {
                count++;
                String service = "";
                for (JsonNode tag : Jsons.array(node, "tags")) {
                    String t = tag.asString("");
                    if (t.startsWith("service:")) {
                        service = t.substring("service:".length());
                    }
                }
                String state = node.path("overall_state").asString("Alert");
                Alert alert = new Alert(
                        String.valueOf(node.path("id").asLong()),
                        id(),
                        Jsons.text(node, "name"),
                        service,
                        "Alert".equalsIgnoreCase(state) ? "critical" : "warning",
                        state.toLowerCase(),
                        ConnectorSupport.parseInstant(Jsons.text(node, "overall_state_modified")),
                        "https://app." + config.site + "/monitors/" + node.path("id").asLong(),
                        Map.of("type", Jsons.text(node, "type"))
                );
                if (Filters.alertMatches(alert, query)) {
                    alerts.add(alert);
                }
            }
            if (count < 100) {
                break;
            }
        }
        return alerts;
    }

    @Override
    public List<ErrorIssue> recentErrors(Queries.ErrorQuery query) {
        return recentLogs(query).stream()
                .map(line -> new ErrorIssue(
                        line.at() + ":" + line.service(),
                        id(),
                        line.message(),
                        line.service(),
                        line.level(),
                        1,
                        line.at(),
                        "",
                        line.message()))
                .toList();
    }

    @Override
    public List<LogLine> recentLogs(Queries.ErrorQuery query) {
        Instant since = query == null || query.since() == null ? Instant.now().minusSeconds(3600) : query.since();
        Instant until = query == null || query.until() == null ? Instant.now() : query.until();
        String service = query == null || query.service() == null ? "*" : query.service();
        Map<String, Object> body = Map.of(
                "filter", Map.of(
                        "from", since.toString(),
                        "to", until.toString(),
                        "query", "service:" + service + " status:error"
                ),
                "page", Map.of("limit", query == null || query.limit() <= 0 ? 50 : query.limit())
        );
        JsonNode root = http.post(config.apiBase() + "/api/v2/logs/events/search", headers(), body);
        List<LogLine> lines = new ArrayList<>();
        for (JsonNode event : Jsons.array(root, "data")) {
            JsonNode attr = event.path("attributes");
            lines.add(new LogLine(
                    ConnectorSupport.parseInstant(attr.path("timestamp").asString("")),
                    attr.path("service").asString(service),
                    attr.path("status").asString("error"),
                    attr.path("message").asString(""),
                    id()
            ));
        }
        return lines;
    }

    @Override
    public Optional<MetricSnapshot> metricsSnapshot(Queries.MetricQuery query) {
        if (query == null || query.service() == null) {
            return Optional.empty();
        }
        Instant since = query.since() == null ? Instant.now().minusSeconds(3600) : query.since();
        Instant until = query.until() == null ? Instant.now() : query.until();
        String q = "avg:trace.http.request.duration{service:" + query.service() + "}";
        String url = config.apiBase() + "/api/v1/query?from=" + since.getEpochSecond()
                + "&to=" + until.getEpochSecond() + "&query=" + JsonHttp.enc(q);
        JsonNode root = http.get(url, headers());
        List<MetricPoint> points = new ArrayList<>();
        for (JsonNode series : Jsons.array(root, "series")) {
            JsonNode pointlist = series.path("pointlist");
            if (pointlist.isArray() && pointlist.size() > 0) {
                JsonNode last = pointlist.get(pointlist.size() - 1);
                if (last.isArray() && last.size() >= 2) {
                    points.add(new MetricPoint(series.path("metric").asString(q), last.get(1).asDouble(), "",
                            Instant.ofEpochMilli(last.get(0).asLong())));
                }
            }
        }
        return Optional.of(new MetricSnapshot(query.service(), id(), since, until, points,
                points.isEmpty() ? "No Datadog metric points returned." : "Datadog metric snapshot."));
    }

    @Override
    public List<ChangeEvent> recentChanges(Queries.ChangeQuery query) {
        Instant since = query == null || query.since() == null ? Instant.now().minusSeconds(6 * 3600) : query.since();
        Instant until = query == null || query.until() == null ? Instant.now() : query.until();
        String url = config.apiBase() + "/api/v1/events?start=" + since.getEpochSecond() + "&end=" + until.getEpochSecond()
                + "&tags=" + JsonHttp.enc("source:deploy");
        JsonNode root = http.get(url, headers());
        List<ChangeEvent> changes = new ArrayList<>();
        for (JsonNode event : Jsons.array(root, "events")) {
            String service = "";
            for (JsonNode tag : Jsons.array(event, "tags")) {
                String t = tag.asString("");
                if (t.startsWith("service:")) {
                    service = t.substring(8);
                }
            }
            ChangeEvent change = new ChangeEvent(
                    String.valueOf(event.path("id").asLong()),
                    id(),
                    service,
                    "deploy",
                    Jsons.text(event, "title", Jsons.text(event, "text")),
                    Instant.ofEpochSecond(event.path("date_happened").asLong()),
                    Jsons.text(event, "host")
            );
            if (query == null || Filters.serviceMatches(change.service() + " " + change.summary(), query.service())) {
                changes.add(change);
            }
        }
        return changes;
    }

    @Override
    public void probe() {
        http.get(config.apiBase() + "/api/v1/monitor?page=0&page_size=1", headers());
    }
}
