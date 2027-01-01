package io.oncalllens.metrics;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MetricsSourceTest {
    private final SecretRedactor redactor = new SecretRedactor();

    @Test
    void prometheusCompatibleSourceQueriesSeriesLabelsAndAnomalies() {
        FixtureTransport transport = new FixtureTransport()
                .on("GET", "/api/v1/query_range", "/fixtures/prometheus-range.json")
                .on("GET", "/api/v1/query?", "/fixtures/prometheus-query.json")
                .on("GET", "/api/v1/series", "/fixtures/prometheus-series.json")
                .on("GET", "/api/v1/labels", "/fixtures/prometheus-labels.json");
        PrometheusMetricsSource source = new PrometheusMetricsSource(prom("mimir"), new JsonHttp(transport, redactor));

        var instant = source.queryInstant("up", Instant.parse("2024-11-02T14:00:00Z"));
        assertEquals("checkout-api", instant.series().getFirst().labels().get("service"));
        assertEquals(12.5, instant.series().getFirst().samples().getFirst().value());

        var range = source.queryRange("p99", Instant.parse("2024-11-02T13:00:00Z"),
                Instant.parse("2024-11-02T14:10:00Z"), "60s");
        assertEquals(5, range.series().getFirst().samples().size());
        assertEquals("http_requests_total", source.listSeries("{service=\"checkout-api\"}", null, null)
                .getFirst().get("__name__"));
        assertTrue(source.listLabels(null).contains("service"));

        var anomalies = source.detectAnomalies("checkout-api", "p99", Instant.parse("2024-11-02T14:00:00Z"), 60);
        assertFalse(anomalies.anomalies().isEmpty());
        assertTrue(transport.lastUrl().contains("/api/v1/query_range"));
    }

    @Test
    void influxV2AndV3ParseMockedResponses() {
        FixtureTransport v2 = new FixtureTransport().on("POST", "/api/v2/query", "/fixtures/influx-query.csv");
        AppConfig.MetricsSourceConfig influx = new AppConfig.MetricsSourceConfig();
        influx.name = "influx";
        influx.type = "influxdb";
        influx.url = "https://influx.examplecorp.com";
        influx.token = "influx-token";
        influx.org = "lumencart";
        influx.bucket = "metrics";
        InfluxMetricsSource source = new InfluxMetricsSource(influx, new JsonHttp(v2, redactor));
        var range = source.queryRange("from(bucket:\"metrics\")", Instant.parse("2024-11-02T13:00:00Z"),
                Instant.parse("2024-11-02T14:10:00Z"), "60s");
        assertEquals("latency", range.series().getFirst().name());
        assertEquals(3, range.series().getFirst().samples().size());

        FixtureTransport v3 = new FixtureTransport().on("GET", "/api/v3/query_sql", "/fixtures/influx-v3.json");
        influx.version = "v3";
        influx.database = "metrics";
        InfluxMetricsSource sql = new InfluxMetricsSource(influx, new JsonHttp(v3, redactor));
        var sqlRange = sql.queryRange("SELECT * FROM latency", Instant.parse("2024-11-02T13:00:00Z"),
                Instant.parse("2024-11-02T14:10:00Z"), "60s");
        assertEquals(2, sqlRange.series().getFirst().samples().size());
    }

    @Test
    void elasticsearchQueriesMetricsAndLogs() {
        FixtureTransport transport = new FixtureTransport()
                .on("POST", "logs-", "/fixtures/elasticsearch-logs.json")
                .on("POST", "metrics-", "/fixtures/elasticsearch-metrics.json")
                .on("GET", "/_mapping", "/fixtures/elasticsearch-mapping.json");
        AppConfig.MetricsSourceConfig es = new AppConfig.MetricsSourceConfig();
        es.name = "logs";
        es.type = "opensearch";
        es.url = "https://search.examplecorp.com";
        es.apiKey = "es-key";
        es.index = "metrics-*";
        es.logIndex = "logs-*";
        ElasticsearchMetricsSource source = new ElasticsearchMetricsSource(es, new JsonHttp(transport, redactor));
        var range = source.queryRange("checkout-api", Instant.parse("2024-11-02T13:00:00Z"),
                Instant.parse("2024-11-02T14:10:00Z"), "1m");
        assertEquals(2, range.series().getFirst().samples().size());
        assertEquals("http_request_duration_p99_seconds",
                source.listSeries("checkout", null, null).getFirst().get("__name__"));
        assertTrue(source.listLabels(null).contains("metric.value"));
        assertTrue(source.queryLogs("pool", "checkout-api", Instant.parse("2024-11-02T13:00:00Z"),
                Instant.parse("2024-11-02T14:10:00Z"), 10).getFirst().get("message").toString().contains("maxTotal=8"));
    }

    private static AppConfig.MetricsSourceConfig prom(String type) {
        AppConfig.MetricsSourceConfig config = new AppConfig.MetricsSourceConfig();
        config.name = type;
        config.type = type;
        config.url = "https://metrics.examplecorp.com";
        config.bearerToken = "prom-token";
        config.tenant = "team-a";
        return config;
    }
}
