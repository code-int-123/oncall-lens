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
 * Elasticsearch and OpenSearch search APIs for metric histograms and log hits.
 */
public final class ElasticsearchMetricsSource implements MetricsSource {
    private final AppConfig.MetricsSourceConfig config;
    private final JsonHttp http;

    public ElasticsearchMetricsSource(AppConfig.MetricsSourceConfig config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String name() { return config.name; }
    @Override public String type() { return config.type; }
    @Override public boolean enabled() { return config.enabled(); }

    @Override
    public QueryResult queryInstant(String query, Instant time) {
        Instant at = time == null ? Instant.now() : time;
        return queryRange(query, at.minusSeconds(60), at, "1m");
    }

    @Override
    public QueryResult queryRange(String query, Instant start, Instant end, String step) {
        Instant until = end == null ? Instant.now() : end;
        Instant since = start == null ? until.minusSeconds(3600) : start;
        String interval = step == null || step.isBlank() ? "1m" : step;
        Map<String, Object> body = searchBody(query, null, since, until, 0);
        body.put("aggs", Map.of(
                "over_time", Map.of(
                        "date_histogram", Map.of(
                                "field", "@timestamp",
                                "fixed_interval", interval
                        ),
                        "aggs", Map.of("avg_value", Map.of("avg", Map.of("field", metricField())))
                )
        ));
        JsonNode root = http.post(base() + "/" + JsonHttp.enc(index()) + "/_search", headers(), body);
        List<Sample> samples = new ArrayList<>();
        for (JsonNode bucket : Jsons.array(root.path("aggregations").path("over_time"), "buckets")) {
            Instant at = Instant.ofEpochMilli(bucket.path("key").asLong());
            double value = bucket.path("avg_value").path("value").asDouble(bucket.path("doc_count").asDouble());
            samples.add(new Sample(at, value));
        }
        String name = AppConfig.notBlank(query) ? query : metricField();
        return new QueryResult(name(), name, "range", List.of(new Series(name, Map.of("index", index()), samples)));
    }

    @Override
    public List<Map<String, String>> listSeries(String match, Instant start, Instant end) {
        Map<String, Object> body = searchBody(match, null, start, end, 0);
        body.put("aggs", Map.of("names", Map.of("terms", Map.of("field", "metric.name", "size", 50))));
        JsonNode root = http.post(base() + "/" + JsonHttp.enc(index()) + "/_search", headers(), body);
        List<Map<String, String>> series = new ArrayList<>();
        for (JsonNode bucket : Jsons.array(root.path("aggregations").path("names"), "buckets")) {
            series.add(Map.of("__name__", Jsons.text(bucket, "key"), "index", index()));
        }
        return series;
    }

    @Override
    public List<String> listLabels(String match) {
        JsonNode root = http.get(base() + "/" + JsonHttp.enc(index()) + "/_mapping", headers());
        List<String> labels = new ArrayList<>();
        root.properties().forEach(indexEntry -> {
            JsonNode props = indexEntry.getValue().path("mappings").path("properties");
            props.properties().forEach(field -> labels.add(field.getKey()));
        });
        return labels;
    }

    @Override
    public AnomalyReport detectAnomalies(String service, String query, Instant incidentAt, int windowMinutes) {
        Instant at = incidentAt == null ? Instant.now() : incidentAt;
        int window = windowMinutes <= 0 ? 60 : windowMinutes;
        Instant start = at.minusSeconds(window * 60L);
        Instant end = at.plusSeconds(Math.max(5, window / 6) * 60L);
        QueryResult range = queryRange(AppConfig.notBlank(query) ? query : service, start, end, "1m");
        var anomalies = AnomalyDetector.detect(range.series(), at);
        String summary = anomalies.isEmpty()
                ? "No heuristic metric anomalies stood out around the incident window."
                : anomalies.size() + " heuristic metric anomaly(ies) around the incident window.";
        return new AnomalyReport(name(), service, start, end, at, anomalies, summary);
    }

    @Override
    public List<Map<String, Object>> queryLogs(String query, String service, Instant start, Instant end, int limit) {
        Instant until = end == null ? Instant.now() : end;
        Instant since = start == null ? until.minusSeconds(3600) : start;
        Map<String, Object> body = searchBody(query, service, since, until, limit <= 0 ? 50 : limit);
        JsonNode root = http.post(base() + "/" + JsonHttp.enc(logIndex()) + "/_search", headers(), body);
        List<Map<String, Object>> hits = new ArrayList<>();
        for (JsonNode hit : Jsons.array(root.path("hits"), "hits")) {
            JsonNode source = hit.path("_source");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", Jsons.text(hit, "_id"));
            row.put("timestamp", first(Jsons.text(source, "@timestamp"), Jsons.text(source, "timestamp")));
            row.put("service", first(Jsons.text(source, "service"), source.path("service").path("name").asString("")));
            row.put("message", first(Jsons.text(source, "message"), Jsons.text(source, "msg"), source.toString()));
            hits.add(row);
        }
        return hits;
    }

    private Map<String, Object> searchBody(String query, String service, Instant start, Instant end, int size) {
        Instant until = end == null ? Instant.now() : end;
        Instant since = start == null ? until.minusSeconds(3600) : start;
        List<Object> filters = new ArrayList<>();
        filters.add(Map.of("range", Map.of("@timestamp", Map.of("gte", since.toString(), "lte", until.toString()))));
        if (AppConfig.notBlank(service)) {
            filters.add(Map.of("query_string", Map.of("query", "service:" + service + " OR service.name:" + service)));
        }
        Map<String, Object> bool = new LinkedHashMap<>();
        bool.put("filter", filters);
        if (AppConfig.notBlank(query)) {
            bool.put("must", List.of(Map.of("query_string", Map.of("query", query))));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("size", size);
        body.put("query", Map.of("bool", bool));
        return body;
    }

    private Map<String, String> headers() {
        Map<String, String> headers = MetricsAuth.headers(config);
        headers.put("Accept", "application/json");
        headers.put("Content-Type", "application/json");
        return headers;
    }

    private String base() {
        return ConnectorSupport.trimSlash(config.url);
    }

    private String index() {
        return AppConfig.notBlank(config.index) ? config.index : "metrics-*";
    }

    private String logIndex() {
        return AppConfig.notBlank(config.logIndex) ? config.logIndex : "logs-*";
    }

    private String metricField() {
        return AppConfig.notBlank(config.defaultQuery) ? config.defaultQuery : "metric.value";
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
        http.get(base() + "/" + JsonHttp.enc(index()) + "/_mapping", headers());
        http.get(base() + "/" + JsonHttp.enc(logIndex()) + "/_mapping", headers());
    }
}
