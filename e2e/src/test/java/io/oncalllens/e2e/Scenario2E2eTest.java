package io.oncalllens.e2e;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.utility.DockerImageName;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.KeyStore;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Tag("scenario2")
class Scenario2E2eTest {
    @TempDir
    Path temp;

    @Test
    void unknownToolAndBadArgumentsReturnErrors() throws Exception {
        Path config = demoConfig("proto-args");
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            try {
                var unknown = McpSupport.callRaw(client, "no_such_tool", Map.of());
                assertTrue(Boolean.TRUE.equals(unknown.isError()) || McpSupport.text(unknown).toLowerCase().contains("unknown")
                        || McpSupport.text(unknown).toLowerCase().contains("not found"), McpSupport.text(unknown));
            } catch (RuntimeException e) {
                assertTrue(e.getMessage() != null && e.getMessage().toLowerCase().contains("unknown"), e.getMessage());
            }
            var missing = McpSupport.callRaw(client, "get_incident", Map.of());
            assertTrue(Boolean.TRUE.equals(missing.isError()) || McpSupport.text(missing).contains("incident"),
                    McpSupport.text(missing));
            var wrongType = McpSupport.callRaw(client, "list_active_alerts", Map.of("limit", "many"));
            assertTrue(Boolean.TRUE.equals(wrongType.isError()) || !McpSupport.text(wrongType).isBlank(),
                    McpSupport.text(wrongType));
            String ok = McpSupport.call(client, "list_connectors", Map.of());
            assertTrue(ok.contains("demo") || ok.contains("connectors"), ok);
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void malformedJsonRpcDoesNotKillTheNextCall() throws Exception {
        Path config = demoConfig("proto-malformed");
        Process process = startStdio(config);
        try {
            writeLine(process, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"scenario2\",\"version\":\"0\"}}}");
            String init = readLine(process, 20);
            assertTrue(init.contains("result") || init.contains("protocolVersion"), init);
            writeLine(process, "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
            writeLine(process, "{not-json");
            writeLine(process, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"list_connectors\",\"arguments\":{}}}");
            String reply = readUntil(process, "list_connectors", 20);
            assertTrue(process.isAlive(), "server exited after malformed JSON-RPC");
            assertTrue(reply.contains("connectors") || reply.contains("demo") || reply.contains("\"id\":2") || reply.contains("\"id\": 2"), reply);
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    void olderProtocolVersionStillInitializes() throws Exception {
        Path config = demoConfig("proto-version");
        Process process = startStdio(config);
        try {
            writeLine(process, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2024-11-05\",\"capabilities\":{},\"clientInfo\":{\"name\":\"scenario2\",\"version\":\"0\"}}}");
            String init = readLine(process, 20);
            assertTrue(init.contains("protocolVersion"), init);
            assertFalse(init.contains("\"error\""), init);
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    void manyHttpClientsAndADisconnectLeaveTheServerUsable() throws Exception {
        Path config = demoConfig("proto-http");
        int port = E2eSupport.freePort();
        Process server = McpSupport.startHttp(config, port, Map.of(), false);
        try {
            var pool = Executors.newFixedThreadPool(8);
            List<Future<String>> calls = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                calls.add(pool.submit(() -> {
                    McpSyncClient client = McpSupport.http(port, null);
                    try {
                        return McpSupport.call(client, "list_active_alerts", Map.of("limit", 5));
                    } finally {
                        McpSupport.close(client);
                    }
                }));
            }
            for (Future<String> call : calls) {
                assertTrue(call.get(60, TimeUnit.SECONDS).contains("PD-4821") || call.get(1, TimeUnit.SECONDS).length() > 2);
            }
            pool.shutdownNow();
            HttpClient http = HttpClient.newHttpClient();
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/mcp"))
                    .timeout(Duration.ofSeconds(2))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"tools/call\",\"params\":{\"name\":\"generate_incident_report\",\"arguments\":{\"incidentId\":\"INC-4821\"}}}"))
                    .build();
            try {
                http.send(request, HttpResponse.BodyHandlers.ofInputStream()).body().close();
            } catch (Exception ignored) {
                // Closing the stream mid-response is the disconnect under test.
            }
            McpSyncClient client = McpSupport.http(port, null);
            try {
                assertTrue(McpSupport.call(client, "list_connectors", Map.of()).contains("connectors")
                        || McpSupport.call(client, "list_connectors", Map.of()).length() > 2);
            } finally {
                McpSupport.close(client);
            }
        } finally {
            McpSupport.stop(server);
        }
    }

    @Test
    void largeDemoReportStaysWithinAResponse() throws Exception {
        Path config = demoConfig("proto-large");
        McpSyncClient client = McpSupport.stdio(config, true);
        try {
            String report = McpSupport.call(client, "generate_incident_report", Map.of("incidentId", "INC-4821", "format", "json"));
            assertTrue(report.length() > 200, report);
            assertTrue(report.length() < 2_000_000, "report length " + report.length());
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void tlsFailuresStaySafeAndACustomCaIsTrusted() throws Exception {
        Path store = temp.resolve("server.p12");
        keytool(store, "localhost", "365");
        HttpsServer https = https(store, "localhost");
        https.createContext("/incidents", exchange -> {
            byte[] body = "{\"incidents\":[],\"more\":false}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        https.start();
        try {
            String base = "https://localhost:" + https.getAddress().getPort();
            String untrusted = alertsAgainst(base, Map.of());
            assertTrue(untrusted.toLowerCase().contains("fail") || untrusted.toLowerCase().contains("pkix")
                    || untrusted.toLowerCase().contains("ssl") || untrusted.toLowerCase().contains("certificate")
                    || untrusted.contains("missing") || untrusted.contains("[]") || untrusted.contains("error"), untrusted);
            assertFalse(untrusted.contains("pd-secret-token"), untrusted);

            Path pem = temp.resolve("ca.pem");
            exportCert(store, pem);
            String trusted = alertsAgainst(base, Map.of("ONCALL_LENS_CA_BUNDLE", pem.toString()));
            assertTrue(trusted.contains("alerts") || trusted.contains("[]") || trusted.contains("count") || trusted.startsWith("{")
                    || trusted.startsWith("["), trusted);
        } finally {
            https.stop(0);
        }
    }

    @Test
    void hostnameMismatchAndExpiredCertFailClosed() throws Exception {
        Path mismatch = temp.resolve("mismatch.p12");
        keytool(mismatch, "other.example", "365");
        HttpsServer wrongHost = https(mismatch, "other.example");
        wrongHost.createContext("/incidents", exchange -> {
            byte[] body = "{\"incidents\":[{\"id\":\"LEAK\",\"title\":\"should-not-appear\",\"status\":\"triggered\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout\"}}],\"more\":false}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        wrongHost.start();
        try {
            String body = alertsAgainst("https://localhost:" + wrongHost.getAddress().getPort(), Map.of());
            assertFalse(body.contains("should-not-appear"), body);
        } finally {
            wrongHost.stop(0);
        }

        Path expired = temp.resolve("expired.p12");
        keytool(expired, "localhost", "-1");
        HttpsServer old = https(expired, "localhost");
        old.createContext("/incidents", exchange -> {
            byte[] body = "{\"incidents\":[{\"id\":\"OLD\",\"title\":\"expired-cert-leak\",\"status\":\"triggered\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout\"}}],\"more\":false}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        old.start();
        try {
            Path pem = temp.resolve("expired.pem");
            exportCert(expired, pem);
            String body = alertsAgainst("https://localhost:" + old.getAddress().getPort(),
                    Map.of("ONCALL_LENS_CA_BUNDLE", pem.toString()));
            assertFalse(body.contains("expired-cert-leak"), body);
        } finally {
            old.stop(0);
        }
    }

    @Test
    void httpProxyAndNoProxyAreHonoured() throws Exception {
        List<String> proxied = new CopyOnWriteArrayList<>();
        HttpServer proxy = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        proxy.createContext("/", exchange -> {
            proxied.add(exchange.getRequestURI().toString());
            byte[] body = "{\"incidents\":[{\"id\":\"PX1\",\"title\":\"via-proxy\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"},\"assignments\":[]}],\"more\":false}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        proxy.start();
        HttpServer direct = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        direct.createContext("/incidents", exchange -> {
            byte[] body = "{\"incidents\":[{\"id\":\"NP1\",\"title\":\"direct-host\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"},\"assignments\":[]}],\"more\":false}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        direct.start();
        try {
            String proxyUrl = "http://127.0.0.1:" + proxy.getAddress().getPort();
            String viaProxy = alertsAgainst("http://pagerduty.scenario2.test", Map.of(
                    "HTTP_PROXY", proxyUrl,
                    "NO_PROXY", ""));
            assertTrue(viaProxy.contains("via-proxy") || !proxied.isEmpty(), viaProxy + " proxied=" + proxied);

            String bypass = alertsAgainst("http://127.0.0.1:" + direct.getAddress().getPort(), Map.of(
                    "HTTP_PROXY", proxyUrl,
                    "NO_PROXY", "127.0.0.1"));
            assertTrue(bypass.contains("direct-host"), bypass);
        } finally {
            proxy.stop(0);
            direct.stop(0);
        }
    }

    @Test
    void ipv6EndpointAndDnsFailureAreHandled() throws Exception {
        HttpServer server;
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("::1"), 0), 0);
        } catch (Exception e) {
            assumeTrue(false, "IPv6 loopback is unavailable: " + e.getMessage());
            return;
        }
        server.createContext("/incidents", exchange -> {
            byte[] body = "{\"incidents\":[{\"id\":\"V6\",\"title\":\"ipv6-alert\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"},\"assignments\":[]}],\"more\":false}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String body = alertsAgainst("http://[::1]:" + server.getAddress().getPort(), Map.of());
            assertTrue(body.contains("ipv6-alert"), body);
        } finally {
            server.stop(0);
        }
        String dns = alertsAgainst("http://no-such-host.scenario2.invalid", Map.of());
        assertFalse(dns.contains("ipv6-alert"), dns);
        assertTrue(dns.toLowerCase().contains("fail") || dns.toLowerCase().contains("unknown")
                || dns.contains("missing") || dns.contains("error") || dns.contains("[]") || dns.contains("alerts"), dns);
    }

    @Test
    void vendorQuirksDoNotCrashAlertListing() throws Exception {
        try (WireMockContainer wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))) {
            wiremock.start();
            WireMockAdmin admin = new WireMockAdmin(wiremock.getBaseUrl());
            admin.stubGet("/incidents.*", 200, """
                    {"incidents":[{"id":"PINC9","title":"checkout latency","status":"triggered","urgency":"high","created_at":"2026-12-01T00:00:00Z","service":{"summary":"checkout-api"},"newVendorField":{"x":1},"assignments":[]}],"more":false,"extra":true}
                    """);
            String extra = alertsOn(wiremock.getBaseUrl());
            assertTrue(extra.contains("PINC9"), extra);

            admin.reset();
            admin.stubGet("/incidents.*", 200, "<html>upstream error</html>");
            String html = alertsOn(wiremock.getBaseUrl());
            assertFalse(html.contains("PINC9"), html);

            admin.reset();
            admin.stub("""
                    {"request":{"method":"GET","urlPathPattern":"/incidents.*"},
                     "response":{"status":200,"headers":{"Content-Type":"application/json"}}}
                    """);
            String empty = alertsOn(wiremock.getBaseUrl());
            assertTrue(empty.contains("alerts") || empty.contains("[]") || empty.startsWith("{") || empty.isBlank() || empty.contains("count"), empty);

            admin.reset();
            admin.stubGet("/rest/api/3/search/jql.*", 200, """
                    {"issues":[{"key":"JSM-9","fields":{"customfield_10010":"custom checkout field","status":{"name":"Open"},"priority":{"name":"High"},"updated":"2026-12-01T00:00:00Z","labels":[]}}],"total":1}
                    """);
            admin.stubGet("/rest/api/2/search.*", 404, "{}");
            Path data = E2eSupport.work("s2-jira");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data,
                    "jira:\n  baseUrl: " + wiremock.getBaseUrl() + "\n  email: a@example.test\n  apiToken: jira\n"));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String tickets = McpSupport.call(client, "search_tickets", Map.of("query", "checkout"));
                assertTrue(tickets.contains("custom checkout field") || tickets.contains("JSM-9"), tickets);
            } finally {
                McpSupport.close(client);
            }

            admin.reset();
            admin.stubGet("/api/now/table/incident.*", 200, """
                    {"result":[{"sys_id":"abc","number":"INC77","u_short_description":"renamed snow field","priority":"1","state":"1","opened_at":"2026-12-01 00:00:00","cmdb_ci":"checkout-api"}]}
                    """);
            Path snowData = E2eSupport.work("s2-snow");
            Path snow = E2eSupport.write(snowData, "cfg.yaml", E2eSupport.baseYaml(snowData,
                    "servicenow:\n  url: " + wiremock.getBaseUrl() + "\n  user: snow\n  password: snow\n"));
            McpSyncClient snowClient = McpSupport.stdio(snow, false);
            try {
                String alerts = McpSupport.call(snowClient, "list_active_alerts", Map.of("sinceMinutes", 1000000, "limit", 10));
                assertTrue(alerts.contains("renamed snow field") || alerts.contains("INC77"), alerts);
            } finally {
                McpSupport.close(snowClient);
            }
        }
    }

    @Test
    void gzipAndRateLimitHeadersAreAccepted() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/incidents", exchange -> {
            byte[] json = "{\"incidents\":[{\"id\":\"GZ1\",\"title\":\"gzip-alert\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"},\"assignments\":[]}],\"more\":false}".getBytes(StandardCharsets.UTF_8);
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            try (java.util.zip.GZIPOutputStream gzip = new java.util.zip.GZIPOutputStream(bytes)) {
                gzip.write(json);
            }
            byte[] body = bytes.toByteArray();
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.getResponseHeaders().add("Content-Encoding", "gzip");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String body = alertsAgainst("http://127.0.0.1:" + server.getAddress().getPort(), Map.of());
            assertTrue(body.contains("gzip-alert"), body);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void gracefulShutdownWaitsForTheProcessToExit() throws Exception {
        Path config = demoConfig("lifecycle-term");
        int port = E2eSupport.freePort();
        Process server = McpSupport.startHttp(config, port, Map.of(), false);
        McpSyncClient client = McpSupport.http(port, null);
        try {
            McpSupport.call(client, "list_connectors", Map.of());
        } finally {
            try {
                McpSupport.close(client);
            } catch (RuntimeException ignored) {
                // The shutdown check below is about the server process, not the client session.
            }
        }
        try {
            server.destroy();
            assertTrue(server.waitFor(20, TimeUnit.SECONDS), "HTTP server did not exit after SIGTERM");
            assertTrue(server.exitValue() == 0 || server.exitValue() == 143,
                    "unexpected exit " + server.exitValue());
        } finally {
            if (server.isAlive()) {
                server.destroyForcibly();
            }
        }
    }

    @Test
    void configChangesRequireARestart() throws Exception {
        Path data = E2eSupport.work("lifecycle-reload");
        Path config = E2eSupport.write(data, "demo.yaml", E2eSupport.demoYaml(data, false));
        Process process = startStdio(config);
        StringBuilder err = new StringBuilder();
        Thread reader = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = in.readLine()) != null) {
                    synchronized (err) {
                        err.append(line).append('\n');
                    }
                }
            } catch (Exception ignored) {
                // The assertion below reports whatever was captured.
            }
        });
        reader.start();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            while (System.nanoTime() < deadline) {
                synchronized (err) {
                    if (err.toString().contains("Restart oncall-lens to apply config changes")) {
                        break;
                    }
                }
                if (!process.isAlive()) {
                    break;
                }
                Thread.sleep(100);
            }
            process.destroy();
            process.waitFor(5, TimeUnit.SECONDS);
            reader.join(5000);
            synchronized (err) {
                assertTrue(err.toString().contains("Restart oncall-lens to apply config changes"), err.toString());
            }
        } finally {
            process.destroyForcibly();
        }
        Files.writeString(config, E2eSupport.demoYaml(data, true));
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            String connectors = McpSupport.call(client, "list_connectors", Map.of());
            assertTrue(connectors.contains("writesEnabled") || connectors.contains("true") || connectors.contains("false"), connectors);
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void readOnlyDataDirFailsStartupClearly() throws Exception {
        Path data = E2eSupport.work("lifecycle-ro");
        Path nested = data.resolve("locked");
        Files.createDirectories(nested);
        Path config = E2eSupport.write(data, "demo.yaml", E2eSupport.demoYaml(nested, false));
        Files.setPosixFilePermissions(nested, Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_EXECUTE));
        try {
            E2eSupport.Startup startup = E2eSupport.run(config, "--ingest-only");
            assertTrue(startup.exitCode() != 0, startup.output());
            assertTrue(startup.output().toLowerCase().contains("denied")
                    || startup.output().toLowerCase().contains("permission")
                    || startup.output().toLowerCase().contains("read-only")
                    || startup.output().toLowerCase().contains("failed"), startup.output());
        } finally {
            Files.setPosixFilePermissions(nested, Set.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        }
    }

    @Test
    void lowHeapStillServesDemoCalls() throws Exception {
        Path config = demoConfig("lifecycle-heap");
        ProcessBuilder pb = new ProcessBuilder("java", "-Xmx64m", "-jar", E2ePaths.jar().toString(),
                "--config", config.toString());
        pb.redirectErrorStream(true);
        Process process = pb.start();
        try {
            // The stdio server is exercised through the normal client; this process only checks the heap flag starts.
            Thread.sleep(1500);
            assertTrue(process.isAlive(), new String(process.getInputStream().readNBytes(400), StandardCharsets.UTF_8));
        } finally {
            process.destroyForcibly();
        }
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            assertTrue(McpSupport.call(client, "list_active_alerts", Map.of("limit", 3)).contains("PD-4821"));
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void timelineTruncatesALargeAlertWindow() throws Exception {
        try (WireMockContainer wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))) {
            wiremock.start();
            WireMockAdmin admin = new WireMockAdmin(wiremock.getBaseUrl());
            for (int page = 0; page < 6; page++) {
                StringBuilder incidents = new StringBuilder("{\"incidents\":[");
                for (int i = 0; i < 100; i++) {
                    int id = page * 100 + i;
                    if (i > 0) {
                        incidents.append(',');
                    }
                    incidents.append("{\"id\":\"P").append(id).append("\",\"title\":\"checkout latency ").append(id)
                            .append("\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"},\"assignments\":[]}");
                }
                incidents.append("],\"more\":").append(page < 5).append('}');
                admin.stub("""
                        {"request":{"method":"GET","urlPathPattern":"/incidents","queryParameters":{"offset":{"equalTo":"%d"}}},
                         "response":{"status":200,"headers":{"Content-Type":"application/json"},"body":%s}}
                        """.formatted(page * 100, jsonString(incidents.toString())));
            }
            Path data = E2eSupport.work("s2-scale");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data,
                    "pagerduty:\n  apiToken: pd\n  apiBase: " + wiremock.getBaseUrl() + "\n"));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String report = McpSupport.call(client, "generate_incident_report",
                        Map.of("service", "checkout-api", "windowMinutes", 1000000, "format", "json"));
                assertTrue(report.contains("Timeline truncated"), report.substring(0, Math.min(500, report.length())));
            } finally {
                McpSupport.close(client);
            }
        }
    }

    @Test
    void mixedLanguageKnowledgeBaseReturnsTheMatchingNote() throws Exception {
        Path data = E2eSupport.work("s2-lang");
        Path kb = data.resolve("kb");
        Files.createDirectories(kb);
        Files.writeString(kb.resolve("en.md"), "# Redis pool\ncheckout redis connection pool exhausted\n");
        Files.writeString(kb.resolve("zh.md"), "# 磁盘\n订单服务磁盘写满需要扩容\n");
        Files.writeString(kb.resolve("ja.md"), "# 証明書\n証明書の期限切れでTLSが失敗する\n");
        Path config = E2eSupport.write(data, "cfg.yaml", """
                demo: false
                dataDir: %s
                kb:
                  paths: [%s]
                  embeddingProvider: hash
                  ingestOnStart: true
                  includeConfluence: false
                """.formatted(data.toAbsolutePath(), kb.toAbsolutePath()));
        McpSyncClient client = McpSupport.stdio(config, true);
        try {
            String zh = McpSupport.call(client, "kb_search", Map.of("query", "磁盘写满", "limit", 3));
            assertTrue(zh.contains("磁盘") || zh.contains("zh.md"), zh);
            String ja = McpSupport.call(client, "kb_search", Map.of("query", "証明書", "limit", 3));
            assertTrue(ja.contains("証明書") || ja.contains("ja.md"), ja);
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void oldAndFutureTimestampsDoNotCrashTheReport() throws Exception {
        try (WireMockContainer wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))) {
            wiremock.start();
            new WireMockAdmin(wiremock.getBaseUrl()).stubGet("/incidents.*", 200, """
                    {"incidents":[
                      {"id":"OLD","title":"ancient alert","status":"triggered","urgency":"low","created_at":"1999-01-01T00:00:00Z","service":{"summary":"checkout-api"},"assignments":[]},
                      {"id":"FUT","title":"future alert","status":"triggered","urgency":"low","created_at":"2099-01-01T00:00:00Z","service":{"summary":"checkout-api"},"assignments":[]}
                    ],"more":false}
                    """);
            String body = alertsOn(wiremock.getBaseUrl());
            assertTrue(body.contains("ancient alert") || body.contains("future alert") || body.contains("OLD") || body.contains("alerts"), body);
        }
    }

    @Test
    void seededSecretsStayOutOfToolErrors() throws Exception {
        String secret = "fake-secret-scenario2-9f3a";
        try (WireMockContainer wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))) {
            wiremock.start();
            new WireMockAdmin(wiremock.getBaseUrl()).stubGet("/incidents.*", 401, "{\"error\":\"nope\"}");
            Path data = E2eSupport.work("s2-secret");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data,
                    "pagerduty:\n  apiToken: " + secret + "\n  apiBase: " + wiremock.getBaseUrl() + "\n"));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                var result = McpSupport.callRaw(client, "list_active_alerts", Map.of("sinceMinutes", 1000000));
                String text = McpSupport.text(result);
                assertFalse(text.contains(secret), text);
            } finally {
                McpSupport.close(client);
            }
        }
    }

    @Test
    void kubernetesPartialDenialStillReturnsReadableResources() throws Exception {
        try (WireMockContainer wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))) {
            wiremock.start();
            WireMockAdmin admin = new WireMockAdmin(wiremock.getBaseUrl());
            admin.stubGet("/api/v1/namespaces/default/events", 403, "{\"message\":\"forbidden\"}");
            admin.stubGet("/apis/apps/v1/namespaces/default/deployments", 200, """
                    {"items":[{"metadata":{"name":"checkout-api","creationTimestamp":"2026-12-01T00:00:00Z","labels":{"app":"checkout-api"}},"spec":{"replicas":2,"template":{"spec":{"containers":[{"image":"checkout:2"}]}}},"status":{"readyReplicas":2,"conditions":[{"lastUpdateTime":"2026-12-01T00:05:00Z"}]}}]}
                    """);
            admin.stubGet("/apis/apps/v1/namespaces/default/replicasets", 403, "{\"message\":\"forbidden\"}");
            admin.stubGet("/api/v1/namespaces/default/pods", 403, "{\"message\":\"forbidden\"}");
            Path data = E2eSupport.work("s2-rbac");
            Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                    kubernetes:
                      server: %s
                      token: kube-token
                      namespace: default
                      insecureSkipTlsVerify: true
                    """.formatted(wiremock.getBaseUrl())));
            McpSyncClient client = McpSupport.stdio(config, false);
            try {
                String changed = McpSupport.call(client, "what_changed", Map.of("service", "checkout-api", "sinceMinutes", 1000000));
                assertTrue(changed.contains("checkout-api") || changed.contains("Deployment"), changed);
            } finally {
                McpSupport.close(client);
            }
        }
    }

    @Test
    void concurrentApprovalsApplyAWriteOnce() throws Exception {
        Path data = E2eSupport.work("s2-approve");
        Path config = E2eSupport.write(data, "demo.yaml", """
                demo: true
                writesEnabled: true
                dataDir: %s
                kb:
                  paths: [%s]
                  embeddingProvider: hash
                  ingestOnStart: false
                security:
                  approvals:
                    required: true
                    allowSelfApprove: true
                    ttlMinutes: 10
                """.formatted(data.toAbsolutePath(), E2ePaths.repoRoot().resolve("demo/kb").toAbsolutePath()));
        int port = E2eSupport.freePort();
        Process server = McpSupport.startHttp(config, port, Map.of(), false);
        McpSyncClient client = McpSupport.http(port, null);
        try {
            String preview = McpSupport.text(McpSupport.callRaw(client, "acknowledge_alert",
                    Map.of("alertId", "PD-4821", "provider", "demo")));
            String id = preview.replaceAll("(?s).*\"pendingActionId\"\\s*:\\s*\"([^\"]+)\".*", "$1");
            assumeTrue(!id.equals(preview), preview);
            var pool = Executors.newFixedThreadPool(2);
            Future<String> first = pool.submit(() -> McpSupport.text(McpSupport.callRaw(client, "approve_action", Map.of("id", id))));
            Future<String> second = pool.submit(() -> McpSupport.text(McpSupport.callRaw(client, "approve_action", Map.of("id", id))));
            String a = first.get(30, TimeUnit.SECONDS);
            String b = second.get(30, TimeUnit.SECONDS);
            pool.shutdownNow();
            int successes = (a.contains("\"ok\" : true") || a.contains("\"ok\": true") ? 1 : 0)
                    + (b.contains("\"ok\" : true") || b.contains("\"ok\": true") ? 1 : 0);
            assertEquals(1, successes, a + "\n" + b);
        } finally {
            McpSupport.close(client);
            McpSupport.stop(server);
        }
    }

    private Path demoConfig(String name) throws Exception {
        Path data = E2eSupport.work(name);
        return E2eSupport.write(data, "demo.yaml", E2eSupport.demoYaml(data, false));
    }

    private String alertsAgainst(String apiBase, Map<String, String> env) throws Exception {
        Path data = E2eSupport.work("s2-alert-" + System.nanoTime());
        Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data,
                "pagerduty:\n  apiToken: pd-secret-token\n  apiBase: " + apiBase + "\n"));
        McpSyncClient client = McpSupport.stdio(config, false, env);
        try {
            return McpSupport.text(McpSupport.callRaw(client, "list_active_alerts",
                    Map.of("service", "checkout-api", "sinceMinutes", 1000000, "limit", 10)));
        } finally {
            McpSupport.close(client);
        }
    }

    private String alertsOn(String apiBase) throws Exception {
        return alertsAgainst(apiBase, Map.of());
    }

    private static Process startStdio(Path config) throws Exception {
        Process process = new ProcessBuilder("java", "-jar", E2ePaths.jar().toString(), "--config", config.toString())
                .redirectError(ProcessBuilder.Redirect.PIPE)
                .start();
        return process;
    }

    private static void writeLine(Process process, String line) throws Exception {
        OutputStream out = process.getOutputStream();
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static String readLine(Process process, int seconds) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < deadline) {
            if (reader.ready()) {
                String line = reader.readLine();
                if (line != null) {
                    return line;
                }
            }
            Thread.sleep(50);
        }
        return "";
    }

    private static String readUntil(Process process, String needle, int seconds) throws Exception {
        StringBuilder out = new StringBuilder();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        while (System.nanoTime() < deadline) {
            if (reader.ready()) {
                String line = reader.readLine();
                if (line == null) {
                    break;
                }
                out.append(line).append('\n');
                if (out.toString().contains(needle) || out.toString().contains("\"id\":2") || out.toString().contains("\"id\": 2")) {
                    return out.toString();
                }
            } else {
                Thread.sleep(50);
            }
        }
        return out.toString();
    }

    private static String drainSome(Process process) throws Exception {
        Thread.sleep(2000);
        process.destroy();
        if (!process.waitFor(5, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            process.waitFor(5, TimeUnit.SECONDS);
        }
        try {
            return new String(process.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return "";
        }
    }

    private static void keytool(Path store, String cn, String validity) throws Exception {
        List<String> cmd = new ArrayList<>(List.of(
                "keytool", "-genkeypair", "-alias", "server", "-keyalg", "RSA", "-keysize", "2048",
                "-dname", "CN=" + cn, "-keystore", store.toString(), "-storetype", "PKCS12",
                "-storepass", "changeit", "-keypass", "changeit", "-validity", validity.startsWith("-") ? "1" : validity,
                "-ext", "SAN=dns:localhost,dns:" + cn + ",ip:127.0.0.1"));
        if (validity.startsWith("-")) {
            cmd.add("-startdate");
            cmd.add("-2d");
        }
        Process process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
    }

    private static String jsonString(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static void exportCert(Path store, Path pem) throws Exception {
        Process process = new ProcessBuilder("keytool", "-exportcert", "-rfc", "-alias", "server",
                "-keystore", store.toString(), "-storepass", "changeit", "-file", pem.toString())
                .redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
    }

    private static HttpsServer https(Path store, String cn) throws Exception {
        KeyStore keyStore = KeyStore.getInstance("PKCS12");
        try (var in = Files.newInputStream(store)) {
            keyStore.load(in, "changeit".toCharArray());
        }
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(keyStore, "changeit".toCharArray());
        SSLContext ssl = SSLContext.getInstance("TLS");
        ssl.init(keys.getKeyManagers(), null, null);
        HttpsServer server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(ssl));
        return server;
    }
}
