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
import java.util.Locale;
import java.util.Map;

/**
 * InfluxDB HTTP APIs: v2 Flux query and v3 SQL. No vendor SDK.
 */
public final class InfluxMetricsSource implements MetricsSource {
    private final AppConfig.MetricsSourceConfig config;
    private final JsonHttp http;

    public InfluxMetricsSource(AppConfig.MetricsSourceConfig config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String name() { return config.name; }
    @Override public String type() { return config.type; }
    @Override public boolean enabled() { return config.enabled() && AppConfig.notBlank(config.token); }

    @Override
    public QueryResult queryInstant(String query, Instant time) {
        Instant at = time == null ? Instant.now() : time;
        return queryRange(query, at.minusSeconds(60), at, "60s");
    }

    @Override
    public QueryResult queryRange(String query, Instant start, Instant end, String step) {
        Instant until = end == null ? Instant.now() : end;
        Instant since = start == null ? until.minusSeconds(3600) : start;
        if (v3()) {
            return querySql(query, since, until);
        }
        String flux = AppConfig.notBlank(query) ? query : defaultFlux(since, until);
        String csv = http.raw("POST", base() + "/api/v2/query?org=" + JsonHttp.enc(config.org), fluxHeaders(), flux);
        return new QueryResult(name(), flux, "range", parseFluxCsv(csv));
    }

    @Override
    public List<Map<String, String>> listSeries(String match, Instant start, Instant end) {
        if (v3()) {
            QueryResult result = querySql("SHOW TABLES", start, end);
            List<Map<String, String>> series = new ArrayList<>();
            for (Series item : result.series()) {
                series.add(item.labels());
            }
            return series;
        }
        String flux = "import \"influxdata/influxdb/schema\"\nschema.measurements(bucket: \"" + bucket() + "\")";
        String csv = http.raw("POST", base() + "/api/v2/query?org=" + JsonHttp.enc(config.org), fluxHeaders(), flux);
        List<Map<String, String>> series = new ArrayList<>();
        for (Series item : parseFluxCsv(csv)) {
            Map<String, String> labels = new LinkedHashMap<>(item.labels());
            labels.putIfAbsent("__name__", item.name());
            if (match == null || match.isBlank() || labels.toString().contains(match) || item.name().contains(match)) {
                series.add(labels);
            }
        }
        return series;
    }

    @Override
    public List<String> listLabels(String match) {
        if (v3()) {
            return List.of("time", "measurement", "field");
        }
        String flux = "import \"influxdata/influxdb/schema\"\nschema.tagKeys(bucket: \"" + bucket() + "\")";
        String csv = http.raw("POST", base() + "/api/v2/query?org=" + JsonHttp.enc(config.org), fluxHeaders(), flux);
        List<String> labels = new ArrayList<>();
        for (Series item : parseFluxCsv(csv)) {
            if (!item.name().isBlank() && !labels.contains(item.name())) {
                labels.add(item.name());
            }
            for (Sample ignored : item.samples()) {
                // tag key queries often return the key in _value; keep names from labels too
            }
            item.labels().values().forEach(value -> {
                if (value != null && !value.isBlank() && !labels.contains(value)) {
                    labels.add(value);
                }
            });
        }
        return labels;
    }

    @Override
    public AnomalyReport detectAnomalies(String service, String query, Instant incidentAt, int windowMinutes) {
        Instant at = incidentAt == null ? Instant.now() : incidentAt;
        int window = windowMinutes <= 0 ? 60 : windowMinutes;
        Instant start = at.minusSeconds(window * 60L);
        Instant end = at.plusSeconds(Math.max(5, window / 6) * 60L);
        String resolved = AppConfig.notBlank(query) ? query : (v3() ? defaultSql(service, start, end) : defaultFlux(start, end, service));
        QueryResult range = queryRange(resolved, start, end, "60s");
        var anomalies = AnomalyDetector.detect(range.series(), at);
        String summary = anomalies.isEmpty()
                ? "No heuristic metric anomalies stood out around the incident window."
                : anomalies.size() + " heuristic metric anomaly(ies) around the incident window.";
        return new AnomalyReport(name(), service, start, end, at, anomalies, summary);
    }

    private QueryResult querySql(String query, Instant start, Instant end) {
        String sql = AppConfig.notBlank(query) ? query : defaultSql("", start, end);
        String url = base() + "/api/v3/query_sql?db=" + JsonHttp.enc(database())
                + "&q=" + JsonHttp.enc(sql) + "&format=json";
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + config.token);
        headers.put("Accept", "application/json");
        String body = http.raw("GET", url, headers, null);
        return new QueryResult(name(), sql, "range", parseSqlJson(body));
    }

    private List<Series> parseSqlJson(String body) {
        JsonNode root = Jsons.parse(body == null || body.isBlank() ? "[]" : body);
        List<Series> series = new ArrayList<>();
        Iterable<JsonNode> rows = root.isArray() ? root : Jsons.array(root, "data");
        Map<String, List<Sample>> grouped = new LinkedHashMap<>();
        Map<String, Map<String, String>> labels = new LinkedHashMap<>();
        for (JsonNode row : rows) {
            String name = first(Jsons.text(row, "measurement"), Jsons.text(row, "_measurement"), Jsons.text(row, "table_name"), "sql");
            Instant at = ConnectorSupport.parseInstant(first(Jsons.text(row, "time"), Jsons.text(row, "_time")));
            double value = row.path("value").asDouble(row.path("_value").asDouble(0));
            grouped.computeIfAbsent(name, key -> new ArrayList<>()).add(new Sample(at == null ? Instant.now() : at, value));
            labels.computeIfAbsent(name, key -> {
                Map<String, String> map = new LinkedHashMap<>();
                map.put("__name__", name);
                return map;
            });
        }
        grouped.forEach((name, samples) -> series.add(new Series(name, labels.get(name), samples)));
        return series;
    }

    static List<Series> parseFluxCsv(String csv) {
        List<Series> series = new ArrayList<>();
        if (csv == null || csv.isBlank()) {
            return series;
        }
        String[] lines = csv.split("\\R");
        List<String> headers = List.of();
        Map<String, List<Sample>> grouped = new LinkedHashMap<>();
        Map<String, Map<String, String>> labelsByName = new LinkedHashMap<>();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            List<String> cols = splitCsv(line);
            if (headers.isEmpty()) {
                headers = cols;
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 0; i < headers.size() && i < cols.size(); i++) {
                row.put(headers.get(i), cols.get(i));
            }
            String name = first(row.get("_measurement"), row.get("_field"), row.get("_value"), "flux");
            Instant at = ConnectorSupport.parseInstant(row.get("_time"));
            double value = parseDouble(row.get("_value"));
            grouped.computeIfAbsent(name, key -> new ArrayList<>()).add(new Sample(at == null ? Instant.now() : at, value));
            labelsByName.computeIfAbsent(name, key -> {
                Map<String, String> labels = new LinkedHashMap<>();
                row.forEach((k, v) -> {
                    if (k != null && !k.isBlank() && !k.startsWith("_") && v != null && !v.isBlank()) {
                        labels.put(k, v);
                    }
                });
                labels.put("__name__", name);
                return labels;
            });
        }
        grouped.forEach((name, samples) -> series.add(new Series(name, labelsByName.get(name), samples)));
        return series;
    }

    private static List<String> splitCsv(String line) {
        List<String> cols = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                quoted = !quoted;
            } else if (c == ',' && !quoted) {
                cols.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cols.add(current.toString());
        return cols;
    }

    private Map<String, String> fluxHeaders() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Token " + config.token);
        headers.put("Accept", "application/csv");
        headers.put("Content-Type", "application/vnd.flux");
        return headers;
    }

    private String defaultFlux(Instant start, Instant end) {
        return defaultFlux(start, end, "");
    }

    private String defaultFlux(Instant start, Instant end, String service) {
        String filter = AppConfig.notBlank(service)
                ? "  |> filter(fn: (r) => r.service == \"" + service.replace("\"", "") + "\")\n"
                : "";
        return "from(bucket: \"" + bucket() + "\")\n"
                + "  |> range(start: " + start + ", stop: " + end + ")\n"
                + filter
                + "  |> limit(n: 200)";
    }

    private String defaultSql(String service, Instant start, Instant end) {
        String where = "time >= '" + start + "' AND time <= '" + end + "'";
        if (AppConfig.notBlank(service)) {
            where += " AND service = '" + service.replace("'", "") + "'";
        }
        return "SELECT * FROM metrics WHERE " + where + " LIMIT 200";
    }

    private boolean v3() {
        return config.version != null && config.version.toLowerCase(Locale.ROOT).contains("3");
    }

    private String bucket() {
        return AppConfig.notBlank(config.bucket) ? config.bucket : "metrics";
    }

    private String database() {
        return AppConfig.notBlank(config.database) ? config.database : bucket();
    }

    private String base() {
        return ConnectorSupport.trimSlash(config.url);
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private static double parseDouble(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            double parsed = Double.parseDouble(value);
            return Double.isFinite(parsed) ? parsed : Double.NaN;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    @Override
    public void probe() {
        Instant now = Instant.now();
        queryRange(v3() ? "SELECT 1" : "from(bucket: \"" + config.bucket.replace("\"", "") + "\") |> range(start: -1m) |> limit(n: 1)",
                now.minusSeconds(60), now, "60s");
    }
}
