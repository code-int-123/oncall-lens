package io.oncalllens.metrics;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.metrics.MetricsModels.AnomalyReport;
import io.oncalllens.metrics.MetricsModels.QueryResult;
import io.oncalllens.metrics.MetricsModels.Sample;
import io.oncalllens.metrics.MetricsModels.Series;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PromQL-compatible HTTP API used by Prometheus, Thanos, Grafana Mimir, Cortex, and VictoriaMetrics.
 */
public final class PrometheusMetricsSource implements MetricsSource {
    private final AppConfig.MetricsSourceConfig config;
    private final JsonHttp http;

    public PrometheusMetricsSource(AppConfig.MetricsSourceConfig config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String name() { return config.name; }
    @Override public String type() { return config.type; }
    @Override public boolean enabled() { return config.enabled(); }

    @Override
    public QueryResult queryInstant(String query, Instant time) {
        Instant at = time == null ? Instant.now() : time;
        String url = base() + "/api/v1/query?query=" + JsonHttp.enc(query) + "&time=" + at.getEpochSecond();
        return new QueryResult(name(), query, "instant", parseSeries(http.get(url, headers()).path("data")));
    }

    @Override
    public QueryResult queryRange(String query, Instant start, Instant end, String step) {
        Instant until = end == null ? Instant.now() : end;
        Instant since = start == null ? until.minusSeconds(3600) : start;
        String resolvedStep = step == null || step.isBlank() ? "60s" : step;
        String url = base() + "/api/v1/query_range?query=" + JsonHttp.enc(query)
                + "&start=" + since.getEpochSecond()
                + "&end=" + until.getEpochSecond()
                + "&step=" + JsonHttp.enc(resolvedStep);
        return new QueryResult(name(), query, "range", parseSeries(http.get(url, headers()).path("data")));
    }

    @Override
    public List<Map<String, String>> listSeries(String match, Instant start, Instant end) {
        Instant until = end == null ? Instant.now() : end;
        Instant since = start == null ? until.minusSeconds(3600) : start;
        String selector = match == null || match.isBlank() ? "{__name__=~\".+\"}" : match;
        String url = base() + "/api/v1/series?match[]=" + JsonHttp.enc(selector)
                + "&start=" + since.getEpochSecond() + "&end=" + until.getEpochSecond();
        List<Map<String, String>> series = new ArrayList<>();
        for (JsonNode node : Jsons.array(http.get(url, headers()), "data")) {
            series.add(labels(node));
        }
        return series;
    }

    @Override
    public List<String> listLabels(String match) {
        String url = base() + "/api/v1/labels";
        if (match != null && !match.isBlank()) {
            url += "?match[]=" + JsonHttp.enc(match);
        }
        List<String> labels = new ArrayList<>();
        for (JsonNode node : Jsons.array(http.get(url, headers()), "data")) {
            labels.add(node.asString(""));
        }
        return labels;
    }

    @Override
    public AnomalyReport detectAnomalies(String service, String query, Instant incidentAt, int windowMinutes) {
        Instant at = incidentAt == null ? Instant.now() : incidentAt;
        int window = windowMinutes <= 0 ? 60 : windowMinutes;
        Instant start = at.minusSeconds(window * 60L);
        Instant end = at.plusSeconds(Math.max(5, window / 6) * 60L);
        String resolved = resolveQuery(service, query);
        QueryResult range = queryRange(resolved, start, end, "60s");
        var anomalies = AnomalyDetector.detect(range.series(), at);
        String summary = anomalies.isEmpty()
                ? "No heuristic metric anomalies stood out around the incident window."
                : anomalies.size() + " heuristic metric anomaly(ies) around the incident window.";
        return new AnomalyReport(name(), service, start, end, at, anomalies, summary);
    }

    private String resolveQuery(String service, String query) {
        if (query != null && !query.isBlank()) {
            return query;
        }
        String template = AppConfig.notBlank(config.defaultQuery)
                ? config.defaultQuery
                : "avg(rate(http_requests_total{service=\"{service}\"}[5m]))";
        return template.replace("{service}", service == null ? "" : service);
    }

    private List<Series> parseSeries(JsonNode data) {
        List<Series> series = new ArrayList<>();
        for (JsonNode result : Jsons.array(data, "result")) {
            Map<String, String> labels = labels(result.path("metric"));
            String name = labels.getOrDefault("__name__", labels.getOrDefault("query", "series"));
            List<Sample> samples = new ArrayList<>();
            JsonNode value = result.get("value");
            if (value != null && value.isArray()) {
                samples.add(sample(value));
            }
            for (JsonNode point : Jsons.array(result, "values")) {
                samples.add(sample(point));
            }
            series.add(new Series(name, labels, samples));
        }
        return series;
    }

    private static Sample sample(JsonNode point) {
        Instant at = Instant.now();
        double value = 0;
        if (point != null && point.isArray() && point.size() >= 2) {
            at = Instant.ofEpochSecond(point.get(0).asLong());
            value = parseFinite(point.get(1).asString("0"));
        }
        return new Sample(at, value);
    }

    private static double parseFinite(String raw) {
        try {
            double value = Double.parseDouble(raw);
            return Double.isFinite(value) ? value : Double.NaN;
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static Map<String, String> labels(JsonNode node) {
        Map<String, String> labels = new LinkedHashMap<>();
        if (node == null || !node.isObject()) {
            return labels;
        }
        for (Map.Entry<String, JsonNode> entry : node.properties()) {
            labels.put(entry.getKey(), entry.getValue().asString(""));
        }
        return labels;
    }

    private Map<String, String> headers() {
        return MetricsAuth.headers(config);
    }

    private String base() {
        return ConnectorSupport.trimSlash(config.url);
    }

    @Override
    public void probe() {
        http.get(base() + "/api/v1/query?query=1", headers());
    }
}
