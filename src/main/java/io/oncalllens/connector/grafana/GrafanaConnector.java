package io.oncalllens.connector.grafana;

import io.oncalllens.http.ConnectorException;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.connector.api.model.Alert;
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

public final class GrafanaConnector implements OpsConnector {
    private final AppConfig.Grafana config;
    private final JsonHttp http;

    public GrafanaConnector(AppConfig.Grafana config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String id() { return "grafana"; }
    @Override public String displayName() { return "Grafana"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() {
        return EnumSet.of(Capability.ALERTS, Capability.METRICS, Capability.LOGS);
    }

    private Map<String, String> headers() {
        return ConnectorSupport.bearer(config.token);
    }

    private String base() {
        return ConnectorSupport.trimSlash(config.url);
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        List<Alert> alerts = new ArrayList<>();
        String url = base() + "/api/alertmanager/grafana/api/v2/alerts";
        for (int page = 0; page < 5 && url != null && !url.isBlank(); page++) {
            var response = http.getResponse(url, headers());
            JsonNode root = io.oncalllens.json.Jsons.parse(response.body() == null || response.body().isBlank() ? "[]" : response.body());
            Iterable<JsonNode> nodes = root.isArray() ? root : Jsons.array(root, "alerts");
            for (JsonNode node : nodes) {
                JsonNode labels = node.path("labels");
                String service = firstNonBlank(labels.path("service").asString(""), labels.path("job").asString(""),
                        labels.path("app").asString(""));
                Alert alert = new Alert(
                        firstNonBlank(Jsons.text(node, "fingerprint"), labels.path("alertname").asString("grafana-alert")),
                        id(),
                        firstNonBlank(labels.path("alertname").asString(""), node.path("annotations").path("summary").asString("Grafana alert")),
                        service,
                        ConnectorSupport.severityFromUrgency(labels.path("severity").asString("warning")),
                        node.path("status").path("state").asString("firing"),
                        ConnectorSupport.parseInstant(Jsons.text(node, "startsAt")),
                        Jsons.text(node, "generatorURL"),
                        Map.of("alertname", labels.path("alertname").asString(""))
                );
                if (Filters.alertMatches(alert, query)) {
                    alerts.add(alert);
                }
            }
            String next = ConnectorSupport.nextFromLinkHeader(response.header("Link"));
            if (next.isBlank()) {
                next = ConnectorSupport.absoluteUrl(config.url, ConnectorSupport.nextLink(root));
            }
            url = next;
        }
        return alerts;
    }

    @Override
    public Optional<MetricSnapshot> metricsSnapshot(Queries.MetricQuery query) {
        if (!AppConfig.notBlank(config.prometheusDatasourceUid) || query == null || query.service() == null) {
            return Optional.empty();
        }
        String promql = "avg(rate(http_requests_total{service=\"" + query.service() + "\"}[5m]))";
        String url = base() + "/api/datasources/proxy/uid/" + JsonHttp.enc(config.prometheusDatasourceUid)
                + "/api/v1/query?query=" + JsonHttp.enc(promql);
        JsonNode root = http.get(url, headers());
        List<MetricPoint> points = new ArrayList<>();
        for (JsonNode result : Jsons.array(root.path("data"), "result")) {
            JsonNode value = result.path("value");
            double v = 0;
            Instant at = Instant.now();
            if (value.isArray() && value.size() >= 2) {
                at = Instant.ofEpochSecond(value.get(0).asLong());
                try {
                    v = Double.parseDouble(value.get(1).asString("0"));
                } catch (NumberFormatException e) {
                    continue;
                }
            }
            if (!Double.isFinite(v)) {
                continue;
            }
            points.add(new MetricPoint(result.path("metric").path("__name__").asString("query"), v, "", at));
        }
        Instant start = query.since() == null ? Instant.now().minusSeconds(3600) : query.since();
        Instant end = query.until() == null ? Instant.now() : query.until();
        return Optional.of(new MetricSnapshot(query.service(), id(), start, end, points,
                points.isEmpty() ? "No Prometheus samples returned." : "Prometheus snapshot via Grafana datasource proxy."));
    }

    @Override
    public List<LogLine> recentLogs(Queries.ErrorQuery query) {
        if (!AppConfig.notBlank(config.lokiDatasourceUid) || query == null) {
            return List.of();
        }
        Instant since = query.since() == null ? Instant.now().minusSeconds(3600) : query.since();
        Instant until = query.until() == null ? Instant.now() : query.until();
        String logql = "{service=\"" + (query.service() == null ? "" : query.service()) + "\"}";
        if (query.service() == null || query.service().isBlank()) {
            logql = "{job=~\".+\"}";
        }
        String url = base() + "/api/datasources/proxy/uid/" + JsonHttp.enc(config.lokiDatasourceUid)
                + "/loki/api/v1/query_range?query=" + JsonHttp.enc(logql)
                + "&start=" + since.getEpochSecond() + "000000000"
                + "&end=" + until.getEpochSecond() + "000000000"
                + "&limit=" + (query.limit() <= 0 ? 50 : query.limit());
        JsonNode root = http.get(url, headers());
        List<LogLine> lines = new ArrayList<>();
        for (JsonNode stream : Jsons.array(root.path("data"), "result")) {
            String service = stream.path("stream").path("service").asString(query.service());
            for (JsonNode value : Jsons.array(stream, "values")) {
                if (value.isArray() && value.size() >= 2) {
                    long nanos = Long.parseLong(value.get(0).asString("0"));
                    lines.add(new LogLine(Instant.ofEpochMilli(nanos / 1_000_000L), service, "info",
                            value.get(1).asString(""), id()));
                }
            }
        }
        return lines;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    @Override
    public void probe() {
        http.get(base() + "/api/alertmanager/grafana/api/v2/alerts", headers());
        probeDatasource("prometheusDatasourceUid", config.prometheusDatasourceUid, "/api/v1/query?query=1");
        probeDatasource("lokiDatasourceUid", config.lokiDatasourceUid, "/loki/api/v1/labels");
    }

    private void probeDatasource(String setting, String uid, String path) {
        if (!AppConfig.notBlank(uid)) {
            return;
        }
        try {
            http.get(base() + "/api/datasources/proxy/uid/" + JsonHttp.enc(uid) + path, headers());
        } catch (ConnectorException e) {
            throw new ConnectorException(setting + ": " + e.getMessage(), e.status());
        }
    }
}
