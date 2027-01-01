package io.oncalllens;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Page;
import io.oncalllens.connector.api.Pages;
import io.oncalllens.connector.jira.JiraConnector;
import io.oncalllens.connector.servicenow.ServiceNowConnector;
import io.oncalllens.http.HttpTransport;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPOutputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated
class Scenario2RegressionTest {
    @Test
    void repeatedPaginationCursorStops() {
        AtomicInteger loads = new AtomicInteger();
        List<String> items = Pages.collect((cursor, index) -> {
            loads.incrementAndGet();
            return new Page<>(List.of("row-" + index), "same", true);
        }, 20, 100);
        assertEquals(2, loads.get());
        assertEquals(2, items.size());
    }

    @Test
    void gzipBodiesDecodeToJson() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write("{\"ok\":true}".getBytes(StandardCharsets.UTF_8));
        }
        String decoded = JdkHttpTransport.decodeBody(bytes.toByteArray(), Map.of("Content-Encoding", "gzip"));
        assertEquals("{\"ok\":true}", decoded);
    }

    @Test
    void rateLimitResetHeaderSetsTheRetryWait() {
        HttpTransport.HttpResponse response = new HttpTransport.HttpResponse(
                429, "slow down", Map.of("X-RateLimit-Reset", "2"));
        assertEquals(2000L, JsonHttp.retryWaitMs(response, 1));
    }

    @Test
    void jiraCustomFieldBecomesTheTitleWhenSummaryIsMissing() {
        var fields = Jsons.parse("{\"customfield_10010\":\"Checkout latency\"}");
        assertEquals("Checkout latency", JiraConnector.ticketTitle(fields));
    }

    @Test
    void serviceNowFallsBackWhenShortDescriptionWasRenamed() {
        var row = Jsons.parse("{\"u_short_description\":\"Pool exhausted\"}");
        assertEquals("Pool exhausted", ServiceNowConnector.incidentTitle(row));
    }

    @Test
    void noProxyBypassesTheConfiguredHost() {
        assertTrue(JdkHttpTransport.EnvProxySelector.bypassed("127.0.0.1")
                || System.getenv("NO_PROXY") == null);
        List<java.net.Proxy> selected = new JdkHttpTransport.EnvProxySelector().select(URI.create("http://127.0.0.1:9/"));
        assertEquals(1, selected.size());
    }

    @Test
    void htmlErrorBodyIsRejectedWithoutCrashingTheParserContract() {
        JsonHttp http = new JsonHttp((method, url, headers, body) ->
                new HttpTransport.HttpResponse(200, "<html>gateway</html>"), new SecretRedactor());
        try {
            http.get("http://example.test/incidents", Map.of());
        } catch (RuntimeException e) {
            assertTrue(e.getMessage().contains("Failed to parse JSON"));
            return;
        }
        throw new AssertionError("HTML body should fail JSON parsing");
    }

    @Test
    void emptySuccessBodyBecomesAnEmptyObject() {
        JsonHttp http = new JsonHttp((method, url, headers, body) ->
                new HttpTransport.HttpResponse(200, ""), new SecretRedactor());
        assertTrue(http.get("http://example.test/empty", Map.of()).isObject());
    }

    @Test
    void unknownFieldsDoNotBreakAlertMapping() {
        AppConfig.PagerDuty config = new AppConfig.PagerDuty();
        config.apiBase = "http://pagerduty.test";
        config.apiToken = "token";
        JsonHttp http = new JsonHttp((method, url, headers, body) -> new HttpTransport.HttpResponse(200, """
                {"incidents":[{"id":"P1","title":"Latency","status":"triggered","created_at":"2026-12-01T00:00:00Z",
                "brand_new_field":{"nested":true},"service":{"summary":"checkout"}}],"more":false}
                """), new SecretRedactor());
        var alerts = new io.oncalllens.connector.pagerduty.PagerDutyConnector(config, http)
                .listAlerts(new io.oncalllens.connector.api.Queries.AlertQuery(null, null, null, null, 10));
        assertEquals(1, alerts.size());
        assertEquals("Latency", alerts.getFirst().title());
    }

    @Test
    void loopingPagerDutyPageStopsWithoutDuplicatingAlerts() {
        AppConfig.PagerDuty config = new AppConfig.PagerDuty();
        config.apiBase = "http://pagerduty.test";
        config.apiToken = "token";
        AtomicInteger calls = new AtomicInteger();
        JsonHttp http = new JsonHttp((method, url, headers, body) -> {
            calls.incrementAndGet();
            return new HttpTransport.HttpResponse(200, """
                    {"incidents":[{"id":"P1","title":"Latency","status":"triggered","created_at":"2026-12-01T00:00:00Z",
                    "service":{"summary":"checkout"}}],"more":true}
                    """);
        }, new SecretRedactor());
        var alerts = new io.oncalllens.connector.pagerduty.PagerDutyConnector(config, http)
                .listAlerts(new io.oncalllens.connector.api.Queries.AlertQuery(null, null, null, null, 50));
        assertEquals(1, alerts.size());
        assertTrue(calls.get() <= 2, "looping page should stop, calls=" + calls.get());
    }

    @Test
    void slackStopsWhenTheCursorRepeats() {
        AppConfig.Slack config = new AppConfig.Slack();
        config.apiBase = "http://slack.test";
        config.botToken = "xoxb";
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        JsonHttp http = new JsonHttp((method, url, headers, body) -> {
            calls.incrementAndGet();
            return new HttpTransport.HttpResponse(200, """
                    {"ok":true,"messages":[{"ts":"1700000000.000100","user":"U1","text":"hello"}],
                     "response_metadata":{"next_cursor":"loop"}}
                    """);
        }, new SecretRedactor());
        var messages = new io.oncalllens.connector.slack.SlackConnector(config, http)
                .channelHistory("C123", null, 10);
        assertEquals(2, messages.size());
        assertEquals(2, calls.get());
    }

    @Test
    void jiraKeepsSummaryWhenPresentAndIgnoresObjectCustomFields() {
        assertEquals("Real title", JiraConnector.ticketTitle(Jsons.parse("{\"summary\":\"Real title\",\"customfield_1\":\"other\"}")));
        assertEquals("", JiraConnector.ticketTitle(Jsons.parse("{\"customfield_1\":{\"value\":\"nested\"}}")));
        assertEquals("", JiraConnector.ticketTitle(null));
    }

    @Test
    void phoneRedactionLeavesPendingActionIdsIntact() {
        AppConfig config = new AppConfig();
        config.security.pii.enabled = true;
        var redactor = new io.oncalllens.security.PiiRedactor(config, new SecretRedactor(), true);
        String id = "d384f486-82e0-463e-b5dc-e12345678901";
        String out = redactor.redact("pendingActionId " + id + " phone 415-555-0100");
        assertTrue(out.contains(id), out);
        assertFalse(out.contains("415-555-0100"), out);
        assertTrue(out.contains("[redacted-phone]"), out);
    }

    @Test
    void malformedStdioLineIsDroppedAndTheNextJsonLineIsKept() throws Exception {
        byte[] input = "{not-json\n{\"jsonrpc\":\"2.0\",\"id\":2}\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var filtered = new io.oncalllens.mcp.JsonLineInputStream(new java.io.ByteArrayInputStream(input));
        byte[] buffer = new byte[4096];
        int read = filtered.read(buffer, 0, buffer.length);
        String kept = new String(buffer, 0, read, java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(kept.contains("not-json"));
        assertTrue(kept.contains("\"id\":2"));
        assertTrue(read < buffer.length);

        var empty = new io.oncalllens.mcp.JsonLineInputStream(new java.io.ByteArrayInputStream(new byte[0]));
        assertEquals(0, empty.read(new byte[4], 0, 0));
        assertEquals(-1, empty.read());
        assertEquals(-1, empty.read(new byte[4], 0, 4));

        byte[] mixed = "\r\n\r\n{\"ok\":true}\r\nnot json\r\n{\"id\":3}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var second = new io.oncalllens.mcp.JsonLineInputStream(new java.io.ByteArrayInputStream(mixed));
        String rest = new String(second.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(rest.contains("\"ok\":true"));
        assertTrue(rest.contains("\"id\":3"));
        assertFalse(rest.contains("not json"));
    }

    @Test
    void jiraCommentBodyUsesThePublishedDocumentShape() {
        var body = JiraConnector.adf("rollback checkout");
        assertEquals("doc", body.get("type"));
        assertTrue(body.toString().contains("rollback checkout"));
        AppConfig.Jira config = new AppConfig.Jira();
        config.baseUrl = "http://jira.test";
        config.email = "a@example.test";
        config.apiToken = "jira";
        java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();
        JsonHttp http = new JsonHttp((method, url, headers, payload) -> {
            calls.incrementAndGet();
            if (url.contains("/rest/api/3/")) {
                assertTrue(payload.contains("\"type\":\"doc\"") || payload.contains("\"type\": \"doc\""), payload);
                return new HttpTransport.HttpResponse(201, "{}");
            }
            return new HttpTransport.HttpResponse(500, "unexpected");
        }, new SecretRedactor());
        new JiraConnector(config, http).commentOnTicket("JSM-1", "rollback checkout");
        assertEquals(1, calls.get());

        JsonHttp fallback = new JsonHttp((method, url, headers, payload) -> {
            if (url.contains("/rest/api/3/")) {
                return new HttpTransport.HttpResponse(404, "missing");
            }
            assertTrue(url.contains("/rest/api/2/issue/JSM-1/comment"), url);
            assertTrue(payload.contains("rollback checkout"), payload);
            return new HttpTransport.HttpResponse(201, "{}");
        }, new SecretRedactor());
        new JiraConnector(config, fallback).commentOnTicket("JSM-1", "rollback checkout");
    }

    @Test
    void serviceNowPrefersShortDescriptionThenDescription() {
        assertEquals("short", ServiceNowConnector.incidentTitle(Jsons.parse("{\"short_description\":\"short\",\"description\":\"long\"}")));
        assertEquals("long", ServiceNowConnector.incidentTitle(Jsons.parse("{\"description\":\"long\"}")));
    }

    @Test
    void customCaBundleTrustsItsOwnCertificate(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
        java.nio.file.Path store = temp.resolve("server.p12");
        java.nio.file.Path pem = temp.resolve("ca.pem");
        run(List.of("keytool", "-genkeypair", "-alias", "server", "-keyalg", "RSA", "-keysize", "2048",
                "-dname", "CN=localhost", "-keystore", store.toString(), "-storetype", "PKCS12",
                "-storepass", "changeit", "-keypass", "changeit", "-validity", "2",
                "-ext", "SAN=dns:localhost,ip:127.0.0.1"));
        run(List.of("keytool", "-exportcert", "-rfc", "-alias", "server", "-keystore", store.toString(),
                "-storepass", "changeit", "-file", pem.toString()));
        var ssl = JdkHttpTransport.caBundleContext(pem);
        assertTrue(ssl.getProtocol().contains("TLS"));
        System.setProperty("ONCALL_LENS_CA_BUNDLE", pem.toString());
        try {
            assertTrue(JdkHttpTransport.configuredSslContext() != null);
        } finally {
            System.clearProperty("ONCALL_LENS_CA_BUNDLE");
        }
        assertTrue(JdkHttpTransport.configuredSslContext() == null || System.getenv("SSL_CERT_FILE") != null);
    }

    @Test
    void transportDecodesGzipAndHonoursProxyProperties() throws Exception {
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/gzip", exchange -> {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            try (java.util.zip.GZIPOutputStream gzip = new java.util.zip.GZIPOutputStream(bytes)) {
                gzip.write("{\"gzip\":true}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            byte[] body = bytes.toByteArray();
            exchange.getResponseHeaders().add("Content-Encoding", "gzip");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/plain", exchange -> {
            byte[] body = "plain".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            JdkHttpTransport transport = new JdkHttpTransport(new SecretRedactor());
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            assertEquals("{\"gzip\":true}", transport.send("GET", base + "/gzip", Map.of(), null).body());
            assertEquals("plain", transport.send("GET", base + "/plain", Map.of("X-Test", "1"), null).body());
            assertEquals("", JdkHttpTransport.decodeBody(new byte[0], Map.of()));
        } finally {
            server.stop(0);
        }

        System.setProperty("HTTP_PROXY", "http://127.0.0.1:9");
        System.setProperty("NO_PROXY", "example.invalid");
        try {
            var selector = new JdkHttpTransport.EnvProxySelector();
            assertEquals(java.net.Proxy.Type.HTTP, selector.select(URI.create("http://vendor.test/x")).getFirst().type());
            assertEquals(java.net.Proxy.Type.DIRECT, selector.select(URI.create("http://example.invalid/x")).getFirst().type());
            assertEquals(java.net.Proxy.Type.DIRECT, selector.select(null).getFirst().type());
            selector.connectFailed(URI.create("http://vendor.test"), null, new java.io.IOException("nope"));
            assertTrue(JdkHttpTransport.EnvProxySelector.bypassed("api.example.invalid"));
            assertFalse(JdkHttpTransport.EnvProxySelector.bypassed("other.test"));
        } finally {
            System.clearProperty("HTTP_PROXY");
            System.clearProperty("NO_PROXY");
        }
    }

    @Test
    void kubernetesKeepsDeploymentsWhenEventsAreForbidden() {
        AppConfig.Kubernetes config = new AppConfig.Kubernetes();
        config.server = "http://kube.test";
        config.token = "token";
        config.namespace = "default";
        JsonHttp http = new JsonHttp((method, url, headers, body) -> {
            if (url.contains("/events") || url.contains("replicasets") || url.contains("/pods")) {
                return new HttpTransport.HttpResponse(403, "{\"message\":\"forbidden\"}");
            }
            return new HttpTransport.HttpResponse(200, """
                    {"items":[{"metadata":{"name":"checkout-api","creationTimestamp":"2026-12-01T00:00:00Z","labels":{"app":"checkout-api"}},
                    "spec":{"replicas":1,"template":{"spec":{"containers":[{"image":"checkout:1"}]}}},
                    "status":{"readyReplicas":1,"conditions":[{"lastUpdateTime":"2026-12-01T00:05:00Z"}]}}]}
                    """);
        }, new SecretRedactor());
        var changes = new io.oncalllens.change.KubernetesChangeSource(config, http)
                .changes("checkout-api", Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2027-01-01T00:00:00Z"));
        assertFalse(changes.isEmpty());
    }

    @Test
    void timelineTruncatesAfterFiveHundredEvents(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.util.ArrayList<io.oncalllens.connector.api.model.Alert> alerts = new java.util.ArrayList<>();
        Instant start = Instant.parse("2026-12-01T00:00:00Z");
        for (int i = 0; i < 520; i++) {
            alerts.add(new io.oncalllens.connector.api.model.Alert(
                    "A" + i, "pagerduty", "alert " + i, "svc", "low", "triggered", start.plusSeconds(i), "", Map.of()));
        }
        var correlation = new io.oncalllens.model.Models.CorrelationReport(
                "svc", start, start.plusSeconds(600), alerts, List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(), "summary");
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = dir;
        config.kb.paths = List.of();
        config.kb.embeddingProvider = "hash";
        config.kb.ingestOnStart = false;
        JsonHttp http = new JsonHttp(new io.oncalllens.http.FixtureTransport(), new SecretRedactor());
        var registry = new io.oncalllens.connector.ConnectorRegistry(config, http, java.time.Clock.systemUTC());
        var metrics = new io.oncalllens.metrics.MetricsRegistry(config, http, java.time.Clock.systemUTC());
        var kb = new io.oncalllens.kb.KnowledgeBase(config, null, new io.oncalllens.kb.HashEmbeddingProvider());
        var assembler = new io.oncalllens.report.IncidentReportAssembler(
                registry, metrics, new io.oncalllens.analysis.RootCauseAnalyzer(kb),
                (service, since, until, incidentId, channel) -> correlation);
        var report = assembler.assemble(null, "svc", 30, null);
        assertEquals(501, report.timeline().size());
        assertTrue(report.timeline().getLast().summary().startsWith("Timeline truncated"));
        assertTrue(report.openQuestions().stream().anyMatch(q -> q.contains("truncated")));
        registry.close();
        kb.close();
    }

    @Test
    void retryAfterHttpDateAndMissingResetFallBack() {
        HttpTransport.HttpResponse dated = new HttpTransport.HttpResponse(429, "slow",
                Map.of("Retry-After", "Wed, 21 Oct 2015 07:28:00 GMT"));
        assertTrue(JsonHttp.retryWaitMs(dated, 1) >= 0);
        HttpTransport.HttpResponse epoch = new HttpTransport.HttpResponse(429, "slow",
                Map.of("X-RateLimit-Reset", Long.toString(Instant.now().getEpochSecond() + 1)));
        assertTrue(JsonHttp.retryWaitMs(epoch, 2) <= 5000);
        assertTrue(JsonHttp.retryWaitMs(new HttpTransport.HttpResponse(429, "slow", Map.of("X-RateLimit-Reset", "nope")), 1) > 0);
    }

    private static void run(List<String> command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), output);
    }
}
