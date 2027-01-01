package io.oncalllens.connector;

import com.sun.net.httpserver.HttpServer;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.plugin.GuardedConnector;
import io.oncalllens.connector.plugin.PluginLoader;
import io.oncalllens.connector.plugin.WriteGate;
import io.oncalllens.connector.yaml.YamlHttpConnector;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.JsonPath;
import io.oncalllens.json.Jsons;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PluginAndYamlConnectorTest {
    @TempDir
    Path temp;

    @Test
    void jsonPathReadsObjectsArraysAndIndexes() {
        var root = Jsons.parse("""
                {"incidents":[{"id":"1","components":[{"name":"checkout-api"}]},{"id":"2","components":[{"name":"payments-api"}]}]}
                """);
        assertEquals("1", JsonPath.text(JsonPath.readAll(root, "$.incidents[*]").getFirst(), "$.id"));
        assertEquals("checkout-api", JsonPath.text(root, "$.incidents[0].components[0].name"));
        assertEquals(2, JsonPath.readAll(root, "$.incidents[*].id").size());
        assertTrue(JsonPath.readAll(root, "$.missing").isEmpty());
        assertEquals("", JsonPath.text(root, "$.incidents[9].id"));
    }

    @Test
    void yamlConnectorMapsStatusPageAndPaginatesTickets() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicInteger ticketCalls = new AtomicInteger();
        server.createContext("/api/v2/incidents.json", exchange -> {
            byte[] body = """
                    {"incidents":[{"id":"st-1","name":"Checkout degraded","impact":"major","status":"investigating",
                    "created_at":"2026-01-01T12:00:00Z","shortlink":"https://status.example.test/st-1",
                    "components":[{"name":"checkout-api"}]}]}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/api/v2/tickets", exchange -> {
            int page = ticketCalls.incrementAndGet();
            String json = page == 1
                    ? "[{\"id\":11,\"subject\":\"Checkout timeout\",\"status\":2,\"priority\":3,\"updated_at\":\"2026-01-01T12:00:00Z\",\"description_text\":\"mail alex@examplecorp.com\",\"custom_fields\":{\"cf_service\":\"checkout-api\"},\"url\":\"https://tickets.example.test/11\"},{\"id\":12,\"subject\":\"Payments delay\",\"status\":2,\"priority\":2,\"updated_at\":\"2026-01-01T12:05:00Z\",\"description_text\":\"retry\",\"custom_fields\":{\"cf_service\":\"payments-api\"},\"url\":\"https://tickets.example.test/12\"}]"
                    : "[]";
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            JsonHttp http = new JsonHttp(new JdkHttpTransport(new SecretRedactor()), new SecretRedactor());

            AppConfig.HttpConnectorConfig status = new AppConfig.HttpConnectorConfig();
            status.id = "statuspage";
            status.displayName = "Status";
            status.baseUrl = base;
            AppConfig.Endpoint alerts = new AppConfig.Endpoint();
            alerts.path = "/api/v2/incidents.json";
            alerts.items = "$.incidents";
            alerts.fields.put("id", "$.id");
            alerts.fields.put("title", "$.name");
            alerts.fields.put("service", "$.components[0].name");
            alerts.fields.put("severity", "$.impact");
            alerts.fields.put("status", "$.status");
            alerts.fields.put("startedAt", "$.created_at");
            alerts.fields.put("url", "$.shortlink");
            status.endpoints.put("alerts", alerts);
            YamlHttpConnector statusConnector = new YamlHttpConnector(status, http);
            assertEquals("checkout-api", statusConnector.listAlerts(Queries.AlertQuery.defaults()).getFirst().service());
            assertTrue(statusConnector.health().ok());
            assertEquals("yaml", statusConnector.descriptor().origin());

            AppConfig.HttpConnectorConfig tickets = new AppConfig.HttpConnectorConfig();
            tickets.id = "freshdesk";
            tickets.baseUrl = base;
            tickets.authType = "basic";
            tickets.username = "key";
            tickets.password = "X";
            tickets.pagination.style = "page";
            tickets.pagination.pageSize = 2;
            tickets.pagination.maxPages = 3;
            tickets.rateLimitPerSecond = 100;
            AppConfig.Endpoint ticketEndpoint = new AppConfig.Endpoint();
            ticketEndpoint.path = "/api/v2/tickets";
            ticketEndpoint.items = "$";
            ticketEndpoint.fields.put("id", "$.id");
            ticketEndpoint.fields.put("title", "$.subject");
            ticketEndpoint.fields.put("status", "$.status");
            ticketEndpoint.fields.put("priority", "$.priority");
            ticketEndpoint.fields.put("updatedAt", "$.updated_at");
            ticketEndpoint.fields.put("snippet", "$.description_text");
            ticketEndpoint.fields.put("service", "$.custom_fields.cf_service");
            ticketEndpoint.fields.put("url", "$.url");
            tickets.endpoints.put("tickets", ticketEndpoint);
            YamlHttpConnector ticketConnector = new YamlHttpConnector(tickets, http);
            var found = ticketConnector.searchTickets(new Queries.TicketQuery("Checkout", null, null, null, 10));
            assertEquals(1, found.size());
            assertEquals("11", found.getFirst().id());
            assertTrue(ticketCalls.get() >= 1);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void yamlConnectorSurfacesHttpAndAuthFailures() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/alerts", exchange -> {
            byte[] body = "nope".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(401, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            AppConfig.HttpConnectorConfig config = new AppConfig.HttpConnectorConfig();
            config.id = "broken";
            config.baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            config.authType = "bearer";
            config.token = "bad";
            AppConfig.Endpoint alerts = new AppConfig.Endpoint();
            alerts.path = "/alerts";
            alerts.items = "$";
            config.endpoints.put("alerts", alerts);
            YamlHttpConnector connector = new YamlHttpConnector(config, new JsonHttp(new JdkHttpTransport(new SecretRedactor()), new SecretRedactor()));
            assertThrows(RuntimeException.class, () -> connector.listAlerts(Queries.AlertQuery.defaults()));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void loadsSamplePluginJarAndHonoursChecksumPins() throws Exception {
        Path jar = sampleJar();
        Path plugins = temp.resolve("plugins");
        Files.createDirectories(plugins);
        Path copied = plugins.resolve("sample-connector.jar");
        Files.copy(jar, copied);

        AppConfig config = new AppConfig();
        config.demo = true;
        config.plugins.directory = plugins.toString();
        ConnectorRegistry registry = new ConnectorRegistry(config, http(), Clock.systemUTC());
        assertTrue(registry.find("sample").isPresent());
        assertEquals("Sample checkout latency",
                registry.find("sample").orElseThrow().listAlerts(Queries.AlertQuery.defaults()).getFirst().title());
        assertTrue(registry.statuses(config).stream().anyMatch(s -> s.id().equals("sample")));
        assertFalse(registry.plugins().isEmpty());
        registry.close();

        config.plugins.pins.put("sample-connector.jar", "sha256:deadbeef");
        assertThrows(IllegalStateException.class, () -> new ConnectorRegistry(config, http(), Clock.systemUTC()));

        String sha = PluginLoader.sha256(copied);
        config.plugins.pins.put("sample-connector.jar", "sha256:" + sha);
        ConnectorRegistry pinned = new ConnectorRegistry(config, http(), Clock.systemUTC());
        assertTrue(pinned.find("sample").isPresent());
        pinned.close();
    }

    @Test
    void guardedPluginWritesNeedTheHostGateAndRedactPii() {
        AppConfig config = new AppConfig();
        config.security.pii.enabled = true;
        PiiRedactor pii = new PiiRedactor(config, new SecretRedactor(), true);
        OpsConnector sample = new OpsConnector() {
            @Override public String id() { return "guarded"; }
            @Override public String displayName() { return "Guarded"; }
            @Override public boolean enabled() { return true; }
            @Override public java.util.Set<io.oncalllens.connector.api.Capability> capabilities() {
                return java.util.Set.of(io.oncalllens.connector.api.Capability.ALERTS, io.oncalllens.connector.api.Capability.WRITE_ACK);
            }
            @Override public List<io.oncalllens.connector.api.model.Alert> listAlerts(Queries.AlertQuery query) {
                return List.of(new io.oncalllens.connector.api.model.Alert("1", id(), "mail alex@examplecorp.com",
                        "checkout-api", "warning", "firing", java.time.Instant.now(), "", Map.of()));
            }
            @Override public void acknowledgeAlert(String alertId) {}
        };
        GuardedConnector guarded = new GuardedConnector(sample, pii);
        assertFalse(guarded.listAlerts(Queries.AlertQuery.defaults()).getFirst().title().contains("alex@examplecorp.com"));
        assertThrows(SecurityException.class, () -> guarded.acknowledgeAlert("1"));
        WriteGate.call(() -> {
            guarded.acknowledgeAlert("1");
            return null;
        });
        assertFalse(WriteGate.isOpen());
    }

    private JsonHttp http() {
        SecretRedactor redactor = new SecretRedactor();
        return new JsonHttp(new JdkHttpTransport(redactor), redactor);
    }

    private Path sampleJar() throws Exception {
        Path jar = Path.of("examples/sample-connector/target/sample-connector.jar");
        if (!Files.isRegularFile(jar)) {
            compileSampleJar(jar);
        }
        assertTrue(Files.isRegularFile(jar), "sample connector jar");
        return jar;
    }

    private static void compileSampleJar(Path jar) throws Exception {
        Path api = Path.of("connector-api/target/oncall-lens-connector-api-" + io.oncalllens.Version.VALUE + ".jar");
        assertTrue(Files.isRegularFile(api), "connector-api jar; run ./scripts/install-modules.sh first");
        Path src = Path.of("examples/sample-connector/src/main/java");
        Path resources = Path.of("examples/sample-connector/src/main/resources");
        Path classes = Path.of("examples/sample-connector/target/test-classes-fallback");
        Files.createDirectories(classes);
        List<String> sources;
        try (var walk = Files.walk(src)) {
            sources = walk.filter(path -> path.toString().endsWith(".java")).map(Path::toString).toList();
        }
        List<String> compile = new java.util.ArrayList<>();
        compile.add("javac");
        compile.add("-cp");
        compile.add(api.toString());
        compile.add("-d");
        compile.add(classes.toString());
        compile.addAll(sources);
        Process javac = new ProcessBuilder(compile).inheritIO().start();
        assertEquals(0, javac.waitFor());
        Path service = resources.resolve("META-INF/services/io.oncalllens.connector.api.ConnectorProvider");
        Path destService = classes.resolve("META-INF/services/io.oncalllens.connector.api.ConnectorProvider");
        Files.createDirectories(destService.getParent());
        Files.copy(service, destService, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.createDirectories(jar.getParent());
        Process pack = new ProcessBuilder("jar", "cf", jar.toAbsolutePath().toString(), "-C", classes.toString(), ".")
                .inheritIO()
                .start();
        assertEquals(0, pack.waitFor());
    }
}
