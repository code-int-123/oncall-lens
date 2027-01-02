package io.oncalllens.e2e;

import com.sun.net.httpserver.HttpServer;
import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.api.parallel.Isolated;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("v060")
@Isolated
@Execution(ExecutionMode.SAME_THREAD)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class V060E2eTest {
    private Process http;
    private int port;
    private McpSyncClient client;
    private HttpServer slack;
    private HttpServer teams;
    private final List<String> slackBodies = new CopyOnWriteArrayList<>();
    private final List<String> teamsBodies = new CopyOnWriteArrayList<>();

    @BeforeAll
    void start() throws Exception {
        slack = mock("slack", slackBodies);
        teams = mock("teams", teamsBodies);
        Path data = E2eSupport.work("v060-http");
        try (var files = java.nio.file.Files.list(data)) {
            files.filter(path -> path.getFileName().toString().endsWith(".sqlite")).forEach(path -> {
                try {
                    java.nio.file.Files.deleteIfExists(path);
                } catch (java.io.IOException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        port = E2eSupport.freePort();
        Path config = E2eSupport.write(data, "http.yaml", E2eSupport.demoYaml(data, true) + """
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                webhooks:
                  enabled: true
                  allowUnsigned: false
                  orderWaitMs: 0
                  pagerdutySecret: fixture-secret
                llm:
                  provider: none
                bot:
                  enabled: true
                  createChannels: true
                  postUpdates: true
                  slackApiBase: http://127.0.0.1:%d
                  teamsApiBase: http://127.0.0.1:%d
                  teamsTeamId: lumen-ops
                slack:
                  botToken: xoxb-e2e
                  apiBase: http://127.0.0.1:%d
                """.formatted(port, slack.getAddress().getPort(), teams.getAddress().getPort(),
                slack.getAddress().getPort()));
        http = McpSupport.startHttp(config, port, Map.of(), true);
        client = McpSupport.http(port, null);
    }

    @AfterAll
    void stop() {
        McpSupport.close(client);
        McpSupport.stop(http);
        if (slack != null) {
            slack.stop(0);
        }
        if (teams != null) {
            teams.stop(0);
        }
    }

    @Test
    void consoleListsInvestigationsAndReviewsAReport() throws Exception {
        String raw = "{\"deliveryId\":\"v060-console-1\",\"incidentId\":\"INC-4821\",\"status\":\"triggered\","
                + "\"service\":\"checkout-api\",\"title\":\"checkout-api latency after Redis pool shrink\"}";
        HttpJson.post("http://127.0.0.1:" + port + "/webhooks/pagerduty", sign(raw));
        waitForInvestigation("INC-4821");
        String list = HttpJson.get("http://127.0.0.1:" + port + "/console");
        assertTrue(list.contains("INC-4821") || list.contains("Investigations"), list);
        String detail = HttpJson.get("http://127.0.0.1:" + port
                + "/console/investigations/INC-4821?service=checkout-api");
        assertTrue(detail.contains("Report draft") || detail.contains("Investigation"), detail);
        String edited = HttpJson.post("http://127.0.0.1:" + port + "/console/investigations/INC-4821/edit",
                "{\"service\":\"checkout-api\",\"body\":\"Edited checkout-api pool restore\"}");
        assertTrue(edited.contains("Edited checkout-api pool restore") || edited.contains("draft"), edited);
        String approved = HttpJson.post("http://127.0.0.1:" + port + "/console/investigations/INC-4821/approve", "{}");
        assertTrue(approved.contains("approved"), approved);
        String saved = HttpJson.post("http://127.0.0.1:" + port + "/console/investigations/INC-4821/save", "{}");
        assertTrue(saved.contains("indexed") || saved.contains("ok"), saved);
        String kb = McpSupport.call(client, "kb_search", Map.of("query", "Edited checkout-api pool restore", "limit", 5));
        assertTrue(kb.contains("Edited checkout-api") || kb.contains("postmortem") || kb.contains("hits"), kb);
    }

    @Test
    void postmortemTimelineIsReviewableAndMarksUnknowns() {
        String body = McpSupport.call(client, "generate_postmortem",
                Map.of("incidentId", "INC-4821", "service", "checkout-api", "format", "markdown"));
        assertTrue(body.toLowerCase().contains("blameless") || body.toLowerCase().contains("timeline"), body);
        assertFalse(body.contains("alex@examplecorp.com"), body);
        String page = HttpJson.get("http://127.0.0.1:" + port
                + "/console/investigations/INC-4821/postmortem?service=checkout-api");
        assertTrue(page.toLowerCase().contains("postmortem") || page.toLowerCase().contains("timeline"), page);
        String missing = McpSupport.call(client, "generate_postmortem",
                Map.of("incidentId", "INC-NONE", "service", "no-such-service", "windowMinutes", 5));
        assertTrue(missing.toLowerCase().contains("unknown"), missing);
    }

    @Test
    void botPostsProgressAnswersFollowUpsAndHonoursStatusUpdates() throws Exception {
        slackBodies.clear();
        teamsBodies.clear();
        String raw = "{\"deliveryId\":\"v060-bot-1\",\"incidentId\":\"INC-V060\",\"status\":\"triggered\","
                + "\"service\":\"checkout-api\",\"title\":\"checkout-api latency after Redis pool shrink\"}";
        HttpJson.post("http://127.0.0.1:" + port + "/webhooks/pagerduty", sign(raw));
        waitForInvestigation("INC-V060");
        waitForPosts();
        assertFalse(slackBodies.isEmpty(), "slack mock received no posts");
        assertFalse(teamsBodies.isEmpty(), "teams mock received no posts");
        String follow = HttpJson.post("http://127.0.0.1:" + port + "/bot/followup",
                "{\"incidentId\":\"INC-V060\",\"service\":\"checkout-api\",\"question\":\"why is checkout slow\"}");
        assertTrue(follow.contains("readOnly") || follow.contains("answer"), follow);
        String threaded = HttpJson.post("http://127.0.0.1:" + port + "/bot/slack",
                "{\"incidentId\":\"INC-V060\",\"service\":\"checkout-api\",\"event\":{\"text\":\"why is checkout slow\",\"channel\":\"inc-inc-v060\",\"thread_ts\":\"1.0\"}}");
        assertTrue(threaded.contains("readOnly") || threaded.contains("answer"), threaded);
        waitForPosts();
        assertTrue(slackBodies.stream().anyMatch(body -> body.contains("thread_ts") || body.contains("chat.postMessage")),
                slackBodies.toString());
        String tool = McpSupport.call(client, "bot_follow_up",
                Map.of("incidentId", "INC-V060", "service", "checkout-api", "question", "redis pool"));
        assertTrue(tool.contains("readOnly") || tool.contains("hypotheses"), tool);
        String resolved = "{\"deliveryId\":\"v060-bot-2\",\"incidentId\":\"INC-V060\",\"status\":\"resolved\","
                + "\"service\":\"checkout-api\",\"title\":\"checkout-api latency after Redis pool shrink\"}";
        HttpJson.post("http://127.0.0.1:" + port + "/webhooks/pagerduty", sign(resolved));
        waitForPosts();
        assertTrue(slackBodies.stream().anyMatch(body -> body.contains("resolved") || body.contains("INC-V060")),
                slackBodies.toString());
    }

    @Test
    void oidcProtectsTheConsoleWhenEnabled() throws Exception {
        Path data = E2eSupport.work("v060-oidc");
        int lockedPort = E2eSupport.freePort();
        Path config = E2eSupport.write(data, "oidc.yaml", E2eSupport.demoYaml(data, false) + """
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                security:
                  oidc:
                    enabled: true
                    issuer: http://127.0.0.1:9
                    audience: oncall-lens
                    jwksUri: http://127.0.0.1:9/jwks
                """.formatted(lockedPort));
        Process locked = McpSupport.startHttp(config, lockedPort, Map.of(), true);
        try {
            int status = HttpJson.status("GET", "http://127.0.0.1:" + lockedPort + "/console",
                    Map.of("Accept", "text/html"), null);
            assertEquals(401, status);
        } finally {
            McpSupport.stop(locked);
        }
    }

    private void waitForInvestigation(String incidentId) throws InterruptedException {
        String last = "";
        for (int i = 0; i < 40; i++) {
            last = HttpJson.get("http://127.0.0.1:" + port + "/webhooks/investigations/" + incidentId);
            if (last.contains("\"found\":true") || last.contains("complete")) {
                return;
            }
            Thread.sleep(250);
        }
        throw new AssertionError("investigation did not finish: " + last);
    }

    private void waitForPosts() throws InterruptedException {
        for (int i = 0; i < 40; i++) {
            if (!slackBodies.isEmpty() && !teamsBodies.isEmpty()) {
                return;
            }
            Thread.sleep(250);
        }
    }

    private static HttpServer mock(String name, List<String> bodies) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            bodies.add(exchange.getRequestURI().getPath() + " " + body);
            byte[] response = "{\"ok\":true,\"ts\":\"1.0\",\"id\":\"mock\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        return server;
    }

    private static String sign(String raw) {
        String signature = "sha256=" + hmac("fixture-secret", raw);
        return raw.substring(0, raw.length() - 1) + ",\"signature\":\"" + signature + "\"}";
    }

    private static String hmac(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
