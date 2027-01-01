package io.oncalllens.e2e;

import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;
import dasniko.testcontainers.keycloak.KeycloakContainer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.containers.InfluxDBContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * Shared Testcontainers stack. Started once per JVM and reused by every e2e class.
 */
final class E2eStack {
    private static final Object LOCK = new Object();
    private static E2eStack instance;

    final Network network;
    final PostgreSQLContainer<?> postgres;
    final ElasticsearchContainer search;
    final InfluxDBContainer<?> influx; // raw container type from the InfluxDB module
    final KeycloakContainer keycloak;
    final WireMockContainer wiremock;
    final GenericContainer<?> prometheus;
    final GenericContainer<?> loki;
    final GenericContainer<?> tempo;
    final GenericContainer<?> grafana;
    final GenericContainer<?> sampleApp;
    final ScenarioClock clock;
    String grafanaToken;
    Path stdioConfig;
    Path httpConfig;
    Path oauthConfig;
    Path stdioData;
    Path httpData;
    Path oauthData;
    int httpPort;

    private E2eStack() {
        this.clock = new ScenarioClock(Instant.now());
        this.network = Network.newNetwork();
        Path e2e = E2ePaths.e2eDir();

        this.postgres = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                .withDatabaseName("oncalllens")
                .withUsername("oncalllens")
                .withPassword("oncalllens")
                .withNetwork(network)
                .withNetworkAliases("postgres");

        this.search = new ElasticsearchContainer(
                DockerImageName.parse("opensearchproject/opensearch:2.17.1")
                        .asCompatibleSubstituteFor("docker.elastic.co/elasticsearch/elasticsearch"))
                .withEnv("discovery.type", "single-node")
                .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                .withEnv("DISABLE_INSTALL_DEMO_CONFIG", "true")
                .withEnv("OPENSEARCH_JAVA_OPTS", "-Xms256m -Xmx256m")
                .withEnv("bootstrap.memory_lock", "false")
                .withNetwork(network)
                .withNetworkAliases("opensearch")
                .withStartupTimeout(Duration.ofMinutes(3));
        this.search.setWaitStrategy(Wait.forHttp("/_cluster/health").forPort(9200).forStatusCode(200)
                .withStartupTimeout(Duration.ofMinutes(3)));

        this.influx = new InfluxDBContainer<>(DockerImageName.parse("influxdb:2.7"))
                .withUsername("admin")
                .withPassword("password123")
                .withOrganization("lumencart")
                .withBucket("metrics")
                .withAdminToken("e2e-influx-token")
                .withNetwork(network)
                .withNetworkAliases("influxdb");

        this.keycloak = new KeycloakContainer("quay.io/keycloak/keycloak:26.0.7")
                .withRealmImportFile("/keycloak/lumencart-realm.json")
                .withNetwork(network)
                .withNetworkAliases("keycloak");
        this.keycloak.withCopyFileToContainer(
                MountableFile.forHostPath(e2e.resolve("keycloak/lumencart-realm.json")),
                "/opt/keycloak/data/import/lumencart-realm.json");

        this.wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))
                .withNetwork(network)
                .withNetworkAliases("wiremock");

        this.loki = new GenericContainer<>(DockerImageName.parse("grafana/loki:3.3.2"))
                .withNetwork(network)
                .withNetworkAliases("loki")
                .withExposedPorts(3100)
                .withCopyFileToContainer(MountableFile.forHostPath(e2e.resolve("loki/loki.yml")), "/etc/loki/loki.yml")
                .withCommand("-config.file=/etc/loki/loki.yml")
                .waitingFor(Wait.forHttp("/ready").forPort(3100).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)));

        this.tempo = new GenericContainer<>(DockerImageName.parse("grafana/tempo:2.6.1"))
                .withNetwork(network)
                .withNetworkAliases("tempo")
                .withExposedPorts(3200, 4318)
                .withCopyFileToContainer(MountableFile.forHostPath(e2e.resolve("tempo/tempo.yml")), "/etc/tempo/tempo.yml")
                .withCommand("-config.file=/etc/tempo/tempo.yml")
                .waitingFor(Wait.forHttp("/ready").forPort(3200).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)));

        this.sampleApp = new GenericContainer<>(DockerImageName.parse("python:3.12-alpine"))
                .withNetwork(network)
                .withNetworkAliases("sample-app")
                .withExposedPorts(8080)
                .withCopyFileToContainer(MountableFile.forHostPath(e2e.resolve("sample-app/app.py")), "/app/app.py")
                .withEnv("LOKI_URL", "http://loki:3100")
                .withEnv("TEMPO_OTLP", "http://tempo:4318")
                .withCommand("python", "/app/app.py")
                .waitingFor(Wait.forHttp("/metrics").forPort(8080).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)));

        this.prometheus = new GenericContainer<>(DockerImageName.parse("prom/prometheus:v2.55.1"))
                .withNetwork(network)
                .withNetworkAliases("prometheus")
                .withExposedPorts(9090)
                .withCopyFileToContainer(MountableFile.forHostPath(e2e.resolve("prometheus/prometheus.yml")),
                        "/etc/prometheus/prometheus.yml")
                .waitingFor(Wait.forHttp("/-/ready").forPort(9090).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)));

        this.grafana = new GenericContainer<>(DockerImageName.parse("grafana/grafana:11.4.0"))
                .withNetwork(network)
                .withNetworkAliases("grafana")
                .withExposedPorts(3000)
                .withEnv("GF_SECURITY_ADMIN_USER", "admin")
                .withEnv("GF_SECURITY_ADMIN_PASSWORD", "admin")
                .withEnv("GF_AUTH_ANONYMOUS_ENABLED", "false")
                .withCopyFileToContainer(
                        MountableFile.forHostPath(e2e.resolve("grafana/provisioning")),
                        "/etc/grafana/provisioning")
                .waitingFor(Wait.forHttp("/api/health").forPort(3000).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(2)));
        if (reuseEnabled()) {
            postgres.withReuse(true);
            search.withReuse(true);
            influx.withReuse(true);
            keycloak.withReuse(true);
            wiremock.withReuse(true);
            prometheus.withReuse(true);
            loki.withReuse(true);
            tempo.withReuse(true);
            grafana.withReuse(true);
            sampleApp.withReuse(true);
        }
    }

    private static boolean reuseEnabled() {
        String value = System.getenv("E2E_REUSE");
        return "1".equals(value) || "true".equalsIgnoreCase(value);
    }

    static E2eStack get() {
        synchronized (LOCK) {
            if (instance == null) {
                E2eStack stack = new E2eStack();
                stack.start();
                instance = stack;
            }
            return instance;
        }
    }

    private void start() {
        postgres.start();
        search.start();
        influx.start();
        keycloak.start();
        wiremock.start();
        loki.start();
        tempo.start();
        sampleApp.start();
        prometheus.start();
        grafana.start();

        ScenarioSeeder seeder = new ScenarioSeeder(this);
        seeder.seed();
        this.grafanaToken = seeder.createGrafanaToken();

        try {
            Files.createDirectories(E2ePaths.workDir());
            this.stdioData = E2ePaths.workDir().resolve("stdio-data");
            this.httpData = E2ePaths.workDir().resolve("http-data");
            this.oauthData = E2ePaths.workDir().resolve("oauth-data");
            resetDir(stdioData);
            resetDir(httpData);
            resetOauthStore();
            this.httpPort = freePort();
            ConfigWriter writer = new ConfigWriter(this);
            this.stdioConfig = writer.writeStdio();
            this.httpConfig = writer.writeHttp();
            this.oauthConfig = writer.writeOauth();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to write e2e configs", e);
        }
    }

    String host() {
        return "127.0.0.1";
    }

    String postgresJdbc() {
        return postgres.getJdbcUrl();
    }

    String searchUrl() {
        return "http://" + search.getHost() + ":" + search.getMappedPort(9200);
    }

    String influxUrl() {
        return influx.getUrl();
    }

    String keycloakIssuer() {
        String base = keycloak.getAuthServerUrl();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/realms/lumencart";
    }

    String wiremockUrl() {
        return wiremock.getBaseUrl();
    }

    String prometheusUrl() {
        return "http://" + prometheus.getHost() + ":" + prometheus.getMappedPort(9090);
    }

    String lokiUrl() {
        return "http://" + loki.getHost() + ":" + loki.getMappedPort(3100);
    }

    String tempoUrl() {
        return "http://" + tempo.getHost() + ":" + tempo.getMappedPort(3200);
    }

    String grafanaUrl() {
        return "http://" + grafana.getHost() + ":" + grafana.getMappedPort(3000);
    }

    String sampleUrl() {
        return "http://" + sampleApp.getHost() + ":" + sampleApp.getMappedPort(8080);
    }

    void resetOauthStore() {
        try {
            resetDir(oauthData == null ? E2ePaths.workDir().resolve("oauth-data") : oauthData);
            this.oauthData = E2ePaths.workDir().resolve("oauth-data");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to reset OAuth store", e);
        }
    }

    private static void resetDir(Path dir) throws Exception {
        if (Files.exists(dir)) {
            try (var walk = Files.walk(dir)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (Exception e) {
                        throw new IllegalStateException("Failed to delete " + path, e);
                    }
                });
            }
        }
        Files.createDirectories(dir);
    }

    String passwordToken(String username, String password) {
        String body = "grant_type=password&client_id=oncall-lens&username=" + username + "&password=" + password;
        String json = HttpJson.post(keycloakIssuer() + "/protocol/openid-connect/token",
                Map.of("Content-Type", "application/x-www-form-urlencoded", "Accept", "application/json"),
                body);
        int start = json.indexOf("\"access_token\"");
        if (start < 0) {
            throw new IllegalStateException("Keycloak token response missing access_token: " + json);
        }
        int colon = json.indexOf(':', start);
        int firstQuote = json.indexOf('"', colon + 1);
        int secondQuote = json.indexOf('"', firstQuote + 1);
        return json.substring(firstQuote + 1, secondQuote);
    }

    private static int freePort() {
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        } catch (Exception e) {
            throw new IllegalStateException("No free port for HTTP MCP server", e);
        }
    }

    @SuppressWarnings("unused")
    private static void bindFixedPort(GenericContainer<?> container, int hostPort, int containerPort) {
        container.withCreateContainerCmdModifier(cmd -> cmd.getHostConfig().withPortBindings(
                new PortBinding(Ports.Binding.bindPort(hostPort), new ExposedPort(containerPort))));
    }

    @SuppressWarnings("unused")
    private static Transferable transferable(String content) {
        return Transferable.of(content);
    }
}
