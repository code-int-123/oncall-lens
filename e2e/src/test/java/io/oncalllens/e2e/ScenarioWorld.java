package io.oncalllens.e2e;

import com.sun.net.httpserver.HttpServer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Shared observability stack for the scenario library. Vendor APIs stay on WireMock;
 * metrics, logs, traces, and Postgres are real containers.
 */
final class ScenarioWorld implements AutoCloseable {
    final Network network = Network.newNetwork();
    final WireMockContainer wiremock;
    final ElasticsearchContainer search;
    final GenericContainer<?> loki;
    final GenericContainer<?> grafana;
    final GenericContainer<?> tempo;
    final GenericContainer<?> prometheus;
    final PostgreSQLContainer<?> postgres;
    final HttpServer metrics;
    final AtomicReference<String> metricsBody = new AtomicReference<>("scenario_up 1\n");
    final String grafanaToken;
    final WireMockAdmin admin;

    ScenarioWorld() throws Exception {
        this.wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))
                .withNetwork(network)
                .withNetworkAliases("wiremock");
        this.search = new ElasticsearchContainer(
                DockerImageName.parse("opensearchproject/opensearch:2.17.1")
                        .asCompatibleSubstituteFor("docker.elastic.co/elasticsearch/elasticsearch"))
                .withEnv("discovery.type", "single-node")
                .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                .withEnv("DISABLE_INSTALL_DEMO_CONFIG", "true")
                .withEnv("OPENSEARCH_JAVA_OPTS", "-Xms256m -Xmx256m")
                .withNetwork(network)
                .withStartupTimeout(Duration.ofMinutes(3));
        this.search.setWaitStrategy(Wait.forHttp("/_cluster/health").forPort(9200).forStatusCode(200)
                .withStartupTimeout(Duration.ofMinutes(3)));
        this.loki = new GenericContainer<>(DockerImageName.parse("grafana/loki:3.3.2"))
                .withNetwork(network)
                .withNetworkAliases("loki")
                .withExposedPorts(3100)
                .withCopyFileToContainer(MountableFile.forHostPath(E2ePaths.e2eDir().resolve("loki/loki.yml")),
                        "/etc/loki/loki.yml")
                .withCommand("-config.file=/etc/loki/loki.yml")
                .waitingFor(Wait.forHttp("/ready").forPort(3100).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)));
        this.tempo = new GenericContainer<>(DockerImageName.parse("grafana/tempo:2.6.1"))
                .withNetwork(network)
                .withNetworkAliases("tempo")
                .withExposedPorts(3200, 4318)
                .withCopyFileToContainer(MountableFile.forHostPath(E2ePaths.e2eDir().resolve("tempo/tempo.yml")),
                        "/etc/tempo.yml")
                .withCommand("-config.file=/etc/tempo.yml")
                .waitingFor(Wait.forHttp("/ready").forPort(3200).withStartupTimeout(Duration.ofMinutes(2)));
        this.postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                .withDatabaseName("oncalllens")
                .withUsername("oncalllens")
                .withPassword("oncalllens");
        // A fixed host port keeps the JDBC URL valid after a container restart.
        this.postgres.setPortBindings(java.util.List.of(E2eSupport.freePort() + ":5432"));
        this.metrics = HttpServer.create(new InetSocketAddress("0.0.0.0", 0), 0);
        this.metrics.createContext("/metrics", exchange -> {
            byte[] body = metricsBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        this.metrics.start();

        wiremock.start();
        search.start();
        loki.start();
        tempo.start();
        postgres.start();

        Path data = E2eSupport.work("scenario-world");
        Path provisioning = data.resolve("grafana/datasources");
        Files.createDirectories(provisioning);
        Files.writeString(provisioning.resolve("datasources.yml"), """
                apiVersion: 1
                datasources:
                  - name: Loki
                    type: loki
                    uid: loki
                    access: proxy
                    url: http://loki:3100
                """);
        this.grafana = new GenericContainer<>(DockerImageName.parse("grafana/grafana:11.4.0"))
                .withNetwork(network)
                .withExposedPorts(3000)
                .withEnv("GF_SECURITY_ADMIN_USER", "admin")
                .withEnv("GF_SECURITY_ADMIN_PASSWORD", "admin")
                .withCopyFileToContainer(MountableFile.forHostPath(data.resolve("grafana")),
                        "/etc/grafana/provisioning")
                .waitingFor(Wait.forHttp("/api/health").forPort(3000).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)));
        grafana.start();

        Path promYml = data.resolve("prometheus.yml");
        Files.writeString(promYml, """
                global:
                  scrape_interval: 1s
                scrape_configs:
                  - job_name: scenario
                    static_configs:
                      - targets: ["host.testcontainers.internal:%d"]
                """.formatted(metrics.getAddress().getPort()));
        this.prometheus = new GenericContainer<>(DockerImageName.parse("prom/prometheus:v2.55.1"))
                .withExposedPorts(9090)
                .withExtraHost("host.testcontainers.internal", "host-gateway")
                .withCopyFileToContainer(MountableFile.forHostPath(promYml), "/etc/prometheus/prometheus.yml")
                .waitingFor(Wait.forHttp("/-/ready").forPort(9090).withStartupTimeout(Duration.ofMinutes(2)));
        prometheus.start();

        this.grafanaToken = grafanaToken();
        this.admin = new WireMockAdmin(wiremockUrl());
        ensureIndexes();
    }

    String wiremockUrl() {
        return wiremock.getBaseUrl();
    }

    String searchUrl() {
        return "http://" + search.getHost() + ":" + search.getMappedPort(9200);
    }

    String lokiUrl() {
        return "http://" + loki.getHost() + ":" + loki.getMappedPort(3100);
    }

    String grafanaUrl() {
        return "http://" + grafana.getHost() + ":" + grafana.getMappedPort(3000);
    }

    String tempoUrl() {
        return "http://" + tempo.getHost() + ":" + tempo.getMappedPort(3200);
    }

    String tempoOtlp() {
        return "http://127.0.0.1:" + tempo.getMappedPort(4318) + "/v1/traces";
    }

    String prometheusUrl() {
        return "http://" + prometheus.getHost() + ":" + prometheus.getMappedPort(9090);
    }

    String postgresUrl() {
        return postgres.getJdbcUrl();
    }

    void setMetrics(String body) {
        metricsBody.set(body);
    }

    void resetVendors() {
        admin.reset();
    }

    void pushLog(String service, String message) {
        String ns = Instant.now().getEpochSecond() + "000000000";
        HttpJson.post(lokiUrl() + "/loki/api/v1/push", """
                {"streams":[{"stream":{"service":"%s","job":"%s"},"values":[["%s",%s]]}]}
                """.formatted(service, service, ns, jsonString(message)));
    }

    void pushTrace(String service, String traceId, String name, boolean error) {
        long start = Instant.now().minusSeconds(30).toEpochMilli() * 1_000_000L;
        long end = start + 1_800_000_000L;
        HttpJson.post(tempoOtlp(), """
                {"resourceSpans":[{"resource":{"attributes":[{"key":"service.name","value":{"stringValue":"%s"}}]},
                "scopeSpans":[{"spans":[{"traceId":"%s","spanId":"00f067aa0ba902b7","name":%s,"kind":2,
                "startTimeUnixNano":"%d","endTimeUnixNano":"%d","status":{"code":%d}}]}]}]}
                """.formatted(service, traceId, jsonString(name), start, end, error ? 2 : 1));
    }

    void indexMetric(String service, String metric, double value, Instant at) {
        HttpJson.post(searchUrl() + "/metrics-scenario/_doc?refresh=true", """
                {"@timestamp":"%s","service":"%s","metric.name":"%s","metric.value":%s}
                """.formatted(at.toString(), service, metric, Double.toString(value)));
    }

    void indexLog(String service, String message, Instant at) {
        HttpJson.post(searchUrl() + "/logs-scenario/_doc?refresh=true", """
                {"@timestamp":"%s","service":"%s","message":%s}
                """.formatted(at.toString(), service, jsonString(message)));
    }

    private void ensureIndexes() {
        HttpJson.put(searchUrl() + "/metrics-scenario", """
                {"mappings":{"properties":{"@timestamp":{"type":"date"},"service":{"type":"keyword"},
                "metric.name":{"type":"keyword"},"metric.value":{"type":"float"}}}}
                """);
        HttpJson.put(searchUrl() + "/logs-scenario", """
                {"mappings":{"properties":{"@timestamp":{"type":"date"},"service":{"type":"keyword"},"message":{"type":"text"}}}}
                """);
    }

    private String grafanaToken() {
        String auth = HttpJson.basic("admin", "admin");
        String created = HttpJson.post(grafanaUrl() + "/api/serviceaccounts",
                Map.of("Authorization", auth, "Content-Type", "application/json", "Accept", "application/json"),
                "{\"name\":\"scenario\",\"role\":\"Admin\",\"isDisabled\":false}");
        String id = created.replaceAll(".*\"id\"\\s*:\\s*(\\d+).*", "$1");
        String tokenJson = HttpJson.post(grafanaUrl() + "/api/serviceaccounts/" + id + "/tokens",
                Map.of("Authorization", auth, "Content-Type", "application/json", "Accept", "application/json"),
                "{\"name\":\"scenario\"}");
        return tokenJson.replaceAll(".*\"key\"\\s*:\\s*\"([^\"]+)\".*", "$1");
    }

    static String jsonString(String value) {
        String escaped = value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
        return "\"" + escaped + "\"";
    }

    @Override
    public void close() {
        metrics.stop(0);
        prometheus.stop();
        grafana.stop();
        tempo.stop();
        loki.stop();
        search.stop();
        wiremock.stop();
        postgres.stop();
        network.close();
    }
}
