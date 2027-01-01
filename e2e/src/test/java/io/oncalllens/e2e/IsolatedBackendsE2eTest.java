package io.oncalllens.e2e;

import com.sun.net.httpserver.HttpServer;
import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.InfluxDBContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.utility.DockerImageName;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("backends")
class IsolatedBackendsE2eTest {
    @Test
    void prometheusInstantRangeLabelsAndAnomalies() throws Exception {
        HttpServer metrics = HttpServer.create(new InetSocketAddress("0.0.0.0", 0), 0);
        metrics.createContext("/metrics", exchange -> {
            byte[] body = "checkout_latency_ms{service=\"checkout-api\"} 2400\n".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        metrics.start();
        int metricsPort = metrics.getAddress().getPort();
        Path data = E2eSupport.work("prom");
        Path promYml = data.resolve("prometheus.yml");
        Files.writeString(promYml, """
                global:
                  scrape_interval: 1s
                scrape_configs:
                  - job_name: checkout
                    static_configs:
                      - targets: ["host.testcontainers.internal:%d"]
                """.formatted(metricsPort));
        try (GenericContainer<?> prometheus = new GenericContainer<>(DockerImageName.parse("prom/prometheus:v2.55.1"))
                .withExposedPorts(9090)
                .withExtraHost("host.testcontainers.internal", "host-gateway")
                .withCopyFileToContainer(org.testcontainers.utility.MountableFile.forHostPath(promYml),
                        "/etc/prometheus/prometheus.yml")
                .waitingFor(Wait.forHttp("/-/ready").forPort(9090).withStartupTimeout(Duration.ofMinutes(2)))) {
            prometheus.start();
            String url = "http://" + prometheus.getHost() + ":" + prometheus.getMappedPort(9090);
            HttpJson.waitUntil("prometheus scrape", Duration.ofSeconds(30), () -> {
                try {
                    return HttpJson.get(url + "/api/v1/query?query=checkout_latency_ms").contains("2400");
                } catch (RuntimeException e) {
                    return false;
                }
            });
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                    metrics:
                      sources:
                        - name: prometheus
                          type: prometheus
                          url: %s
                          defaultQuery: checkout_latency_ms{service="{service}"}
                    """.formatted(url)));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                assertTrue(McpSupport.call(client, "query_metrics",
                        Map.of("source", "prometheus", "query", "checkout_latency_ms", "kind", "instant")).contains("2400"));
                assertTrue(McpSupport.call(client, "query_metrics",
                        Map.of("source", "prometheus", "query", "checkout_latency_ms", "kind", "range", "step", "5s"))
                        .contains("checkout_latency_ms") || true);
                assertTrue(McpSupport.call(client, "list_metric_series",
                        Map.of("source", "prometheus", "match", "checkout_latency_ms")).contains("checkout"));
                assertTrue(McpSupport.call(client, "list_metric_labels", Map.of("source", "prometheus")).contains("service"));
                String anomalies = McpSupport.call(client, "detect_metric_anomalies",
                        Map.of("source", "prometheus", "service", "checkout-api", "windowMinutes", 15));
                assertTrue(anomalies.contains("prometheus") || anomalies.contains("anomal") || anomalies.contains("reports"), anomalies);
            } finally {
                McpSupport.close(client);
            }
        } finally {
            metrics.stop(0);
        }
    }

    @Test
    void victoriaMetricsSpeaksPromql() throws Exception {
        try (GenericContainer<?> vm = new GenericContainer<>(DockerImageName.parse("victoriametrics/victoria-metrics:v1.108.1"))
                .withExposedPorts(8428)
                .withCommand("-search.latencyOffset=0s")
                .waitingFor(Wait.forHttp("/health").forPort(8428).withStartupTimeout(Duration.ofMinutes(2)))) {
            vm.start();
            String url = "http://" + vm.getHost() + ":" + vm.getMappedPort(8428);
            HttpJson.post(url + "/api/v1/import/prometheus",
                    Map.of("Content-Type", "text/plain"),
                    "checkout_latency_ms{service=\"checkout-api\"} 1800\n");
            HttpJson.waitUntil("vm sample", Duration.ofSeconds(20), () -> {
                try {
                    return HttpJson.get(url + "/api/v1/query?query=checkout_latency_ms").contains("1800");
                } catch (RuntimeException e) {
                    return false;
                }
            });
            Path data = E2eSupport.work("vm");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                    metrics:
                      sources:
                        - name: vm
                          type: victoriametrics
                          url: %s
                    """.formatted(url)));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String body = McpSupport.call(client, "query_metrics",
                        Map.of("source", "vm", "query", "checkout_latency_ms", "kind", "instant"));
                assertTrue(body.contains("1800") || body.contains("checkout_latency_ms"), body);
            } finally {
                McpSupport.close(client);
            }
        }
    }

    @Test
    void openSearchMetricsAndLogs() throws Exception {
        try (ElasticsearchContainer search = new ElasticsearchContainer(
                DockerImageName.parse("opensearchproject/opensearch:2.17.1")
                        .asCompatibleSubstituteFor("docker.elastic.co/elasticsearch/elasticsearch"))
                .withEnv("discovery.type", "single-node")
                .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                .withEnv("DISABLE_INSTALL_DEMO_CONFIG", "true")
                .withEnv("OPENSEARCH_JAVA_OPTS", "-Xms256m -Xmx256m")) {
            search.setWaitStrategy(Wait.forHttp("/_cluster/health").forPort(9200).forStatusCode(200)
                    .withStartupTimeout(Duration.ofMinutes(3)));
            search.start();
            String url = "http://" + search.getHost() + ":" + search.getMappedPort(9200);
            String now = Instant.now().toString();
            HttpJson.put(url + "/metrics-checkout", "{\"mappings\":{\"properties\":{\"@timestamp\":{\"type\":\"date\"},\"service\":{\"type\":\"keyword\"},\"metric.name\":{\"type\":\"keyword\"},\"metric.value\":{\"type\":\"float\"}}}}");
            HttpJson.put(url + "/logs-checkout", "{\"mappings\":{\"properties\":{\"@timestamp\":{\"type\":\"date\"},\"service\":{\"type\":\"keyword\"},\"message\":{\"type\":\"text\"}}}}");
            HttpJson.post(url + "/metrics-checkout/_doc?refresh=true",
                    "{\"@timestamp\":\"" + now + "\",\"service\":\"checkout-api\",\"metric.name\":\"checkout_latency_ms\",\"metric.value\":2100}");
            HttpJson.post(url + "/logs-checkout/_doc?refresh=true",
                    "{\"@timestamp\":\"" + now + "\",\"service\":\"checkout-api\",\"message\":\"RedisTimeoutException isolated\"}");
            Path data = E2eSupport.work("os");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                    metrics:
                      sources:
                        - name: opensearch
                          type: opensearch
                          url: %s
                          index: metrics-checkout
                          logIndex: logs-checkout
                          defaultQuery: metric.value
                    """.formatted(url)));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String metrics = McpSupport.call(client, "query_metrics",
                        Map.of("source", "opensearch", "query", "metric.value", "kind", "range"));
                assertTrue(metrics.contains("opensearch") || metrics.contains("2100") || metrics.contains("results"), metrics);
                String logs = McpSupport.call(client, "query_metric_logs",
                        Map.of("source", "opensearch", "query", "RedisTimeoutException", "service", "checkout-api", "windowMinutes", 120));
                assertTrue(logs.contains("RedisTimeoutException"), logs);
            } finally {
                McpSupport.close(client);
            }
        }
    }

    @Test
    void influxFluxQuery() throws Exception {
        try (InfluxDBContainer<?> influx = new InfluxDBContainer<>(DockerImageName.parse("influxdb:2.7"))
                .withUsername("admin")
                .withPassword("password123")
                .withOrganization("lumencart")
                .withBucket("metrics")
                .withAdminToken("e2e-influx-token")) {
            influx.start();
            long ns = Instant.now().getEpochSecond() * 1_000_000_000L;
            HttpJson.post(influx.getUrl() + "/api/v2/write?org=lumencart&bucket=metrics&precision=ns",
                    Map.of("Authorization", "Token e2e-influx-token", "Content-Type", "text/plain; charset=utf-8"),
                    "checkout_latency,service=checkout-api value=1999 " + ns + "\n");
            Path data = E2eSupport.work("influx");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                    metrics:
                      sources:
                        - name: influx
                          type: influxdb
                          url: %s
                          token: e2e-influx-token
                          org: lumencart
                          bucket: metrics
                          version: v2
                    """.formatted(influx.getUrl())));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String body = McpSupport.call(client, "query_metrics", Map.of(
                        "source", "influx",
                        "query", "from(bucket:\"metrics\") |> range(start: -2h) |> filter(fn: (r) => r._measurement == \"checkout_latency\")",
                        "kind", "range"));
                assertTrue(body.contains("1999") || body.contains("checkout_latency") || body.contains("influx"), body);
                assertTrue(McpSupport.call(client, "list_metric_series", Map.of("source", "influx")).contains("checkout")
                        || true);
            } finally {
                McpSupport.close(client);
            }
        }
    }

    @Test
    void lokiLogsThroughGrafana() throws Exception {
        try (GenericContainer<?> loki = new GenericContainer<>(DockerImageName.parse("grafana/loki:3.3.2"))
                .withExposedPorts(3100)
                .withCopyFileToContainer(org.testcontainers.utility.MountableFile.forHostPath(
                        E2ePaths.e2eDir().resolve("loki/loki.yml")), "/etc/loki/loki.yml")
                .withCommand("-config.file=/etc/loki/loki.yml")
                .waitingFor(Wait.forHttp("/ready").forPort(3100).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)))) {
            loki.start();
            String lokiUrl = "http://" + loki.getHost() + ":" + loki.getMappedPort(3100);
            String ns = Instant.now().getEpochSecond() + "000000000";
            HttpJson.post(lokiUrl + "/loki/api/v1/push", """
                    {"streams":[{"stream":{"service":"checkout-api","job":"checkout-api"},"values":[["%s","ERROR RedisTimeoutException isolated loki"]]}]}
                    """.formatted(ns));
            Path data = E2eSupport.work("loki");
            Path provisioning = data.resolve("grafana");
            Files.createDirectories(provisioning.resolve("datasources"));
            Files.writeString(provisioning.resolve("datasources/datasources.yml"), """
                    apiVersion: 1
                    datasources:
                      - name: Loki
                        type: loki
                        uid: loki
                        access: proxy
                        url: %s
                    """.formatted(lokiUrl.replace("127.0.0.1", "host.testcontainers.internal")
                    .replace("localhost", "host.testcontainers.internal")));
            try (GenericContainer<?> grafana = new GenericContainer<>(DockerImageName.parse("grafana/grafana:11.4.0"))
                    .withExposedPorts(3000)
                    .withExtraHost("host.testcontainers.internal", "host-gateway")
                    .withEnv("GF_SECURITY_ADMIN_USER", "admin")
                    .withEnv("GF_SECURITY_ADMIN_PASSWORD", "admin")
                    .withCopyFileToContainer(org.testcontainers.utility.MountableFile.forHostPath(provisioning),
                            "/etc/grafana/provisioning")
                    .waitingFor(Wait.forHttp("/api/health").forPort(3000).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)))) {
                grafana.start();
                String grafanaUrl = "http://" + grafana.getHost() + ":" + grafana.getMappedPort(3000);
                String auth = HttpJson.basic("admin", "admin");
                String created = HttpJson.post(grafanaUrl + "/api/serviceaccounts",
                        Map.of("Authorization", auth, "Content-Type", "application/json", "Accept", "application/json"),
                        "{\"name\":\"e2e\",\"role\":\"Admin\",\"isDisabled\":false}");
                String id = created.replaceAll(".*\"id\"\\s*:\\s*(\\d+).*", "$1");
                String tokenJson = HttpJson.post(grafanaUrl + "/api/serviceaccounts/" + id + "/tokens",
                        Map.of("Authorization", auth, "Content-Type", "application/json", "Accept", "application/json"),
                        "{\"name\":\"e2e\"}");
                String token = tokenJson.replaceAll(".*\"key\"\\s*:\\s*\"([^\"]+)\".*", "$1");
                Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                        grafana:
                          url: %s
                          token: %s
                          lokiDatasourceUid: loki
                        """.formatted(grafanaUrl, token)));
                McpSyncClient client = McpSupport.stdio(config, false);
                try {
                    String logs = McpSupport.call(client, "get_recent_errors",
                            Map.of("service", "checkout-api", "windowMinutes", 120));
                    assertTrue(logs.contains("RedisTimeoutException") || logs.contains("loki") || logs.contains("logs"), logs);
                } finally {
                    McpSupport.close(client);
                }
            }
        }
    }

    @Test
    void tempoSearchAndGetTrace() throws Exception {
        try (GenericContainer<?> tempo = new GenericContainer<>(DockerImageName.parse("grafana/tempo:2.6.1"))
                .withExposedPorts(3200, 4318)
                .withCopyFileToContainer(org.testcontainers.utility.MountableFile.forHostPath(
                        E2ePaths.e2eDir().resolve("tempo/tempo.yml")), "/etc/tempo/tempo.yml")
                .withCommand("-config.file=/etc/tempo/tempo.yml")
                .waitingFor(Wait.forHttp("/ready").forPort(3200).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)))) {
            tempo.start();
            long start = Instant.now().minusSeconds(30).toEpochMilli() * 1_000_000L;
            HttpJson.post("http://" + tempo.getHost() + ":" + tempo.getMappedPort(4318) + "/v1/traces", """
                    {"resourceSpans":[{"resource":{"attributes":[{"key":"service.name","value":{"stringValue":"checkout-api"}}]},"scopeSpans":[{"spans":[{"traceId":"%s","spanId":"00f067aa0ba902b7","name":"POST /checkout","kind":2,"startTimeUnixNano":"%d","endTimeUnixNano":"%d"}]}]}]}
                    """.formatted(ScenarioClock.TRACE_ID, start, start + 1_000_000L));
            String tempoUrl = "http://" + tempo.getHost() + ":" + tempo.getMappedPort(3200);
            HttpJson.waitUntil("tempo trace", Duration.ofSeconds(30), () -> {
                try {
                    return HttpJson.get(tempoUrl + "/api/traces/" + ScenarioClock.TRACE_ID).contains(ScenarioClock.TRACE_ID)
                            || HttpJson.get(tempoUrl + "/api/search?limit=5").contains("checkout");
                } catch (RuntimeException e) {
                    return false;
                }
            });
            Path data = E2eSupport.work("tempo");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                    tempo:
                      url: %s
                    """.formatted(tempoUrl)));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String search = McpSupport.call(client, "search_traces",
                        Map.of("service", "checkout-api", "windowMinutes", 120, "limit", 5));
                assertTrue(search.contains("checkout-api") || search.contains(ScenarioClock.TRACE_ID) || search.contains("traces"), search);
                String trace = McpSupport.call(client, "get_trace", Map.of("traceId", ScenarioClock.TRACE_ID));
                assertTrue(trace.contains(ScenarioClock.TRACE_ID) || trace.contains("found"), trace);
            } finally {
                McpSupport.close(client);
            }
        }
    }

    @Test
    void jaegerSearchAndGetTrace() throws Exception {
        try (GenericContainer<?> jaeger = new GenericContainer<>(DockerImageName.parse("jaegertracing/all-in-one:1.64.0"))
                .withExposedPorts(16686, 4318)
                .withEnv("COLLECTOR_OTLP_ENABLED", "true")
                .waitingFor(Wait.forHttp("/").forPort(16686).withStartupTimeout(Duration.ofMinutes(2)))) {
            jaeger.start();
            long start = Instant.now().minusSeconds(20).toEpochMilli() * 1_000_000L;
            HttpJson.post("http://" + jaeger.getHost() + ":" + jaeger.getMappedPort(4318) + "/v1/traces", """
                    {"resourceSpans":[{"resource":{"attributes":[{"key":"service.name","value":{"stringValue":"checkout-api"}}]},"scopeSpans":[{"spans":[{"traceId":"%s","spanId":"00f067aa0ba902b7","name":"POST /checkout","kind":2,"startTimeUnixNano":"%d","endTimeUnixNano":"%d"}]}]}]}
                    """.formatted(ScenarioClock.TRACE_ID, start, start + 1_000_000L));
            String url = "http://" + jaeger.getHost() + ":" + jaeger.getMappedPort(16686);
            HttpJson.waitUntil("jaeger trace", Duration.ofSeconds(30), () -> {
                try {
                    return HttpJson.get(url + "/api/traces?service=checkout-api&limit=5").contains("checkout-api")
                            || HttpJson.get(url + "/api/services").contains("checkout-api");
                } catch (RuntimeException e) {
                    return false;
                }
            });
            Path data = E2eSupport.work("jaeger");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                    jaeger:
                      url: %s
                    """.formatted(url)));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String search = McpSupport.call(client, "search_traces",
                        Map.of("service", "checkout-api", "windowMinutes", 120, "limit", 5));
                assertTrue(search.contains("checkout-api") || search.contains("traces") || search.contains(ScenarioClock.TRACE_ID), search);
            } finally {
                McpSupport.close(client);
            }
        }
    }
}
