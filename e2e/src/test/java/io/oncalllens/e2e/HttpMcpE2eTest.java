package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("http")
@Tag("stack")
@ResourceLock("e2e-stack")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class HttpMcpE2eTest {
    private E2eStack stack;
    private Process server;
    private String alex;
    private String sam;
    private String pat;

    @BeforeAll
    void start() throws Exception {
        stack = E2eStack.get();
        server = McpSupport.startHttp(stack.httpConfig, stack.httpPort);
        alex = stack.passwordToken("alex", "alex-e2e-pass");
        sam = stack.passwordToken("sam", "sam-e2e-pass");
        pat = stack.passwordToken("pat", "pat-e2e-pass");
    }

    @AfterAll
    void stop() {
        McpSupport.stop(server);
    }

    @Test
    void keycloakTokenIsAcceptedAndBadTokenIsRejected() {
        McpSyncClient client = McpSupport.http(stack.httpPort, alex);
        try {
            assertTrue(McpSupport.toolNames(client).contains("list_connectors"));
            String connectors = McpSupport.call(client, "list_connectors", Map.of());
            assertTrue(connectors.contains("pagerduty"), connectors);
        } finally {
            McpSupport.close(client);
        }

        int missing = HttpJson.status("POST", "http://127.0.0.1:" + stack.httpPort + "/mcp",
                Map.of("Content-Type", "application/json", "Accept", "application/json, text/event-stream"),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"e2e\",\"version\":\"0\"}}}");
        assertEquals(401, missing);

        int bad = HttpJson.status("POST", "http://127.0.0.1:" + stack.httpPort + "/mcp",
                Map.of("Authorization", "Bearer not-a-jwt", "Content-Type", "application/json",
                        "Accept", "application/json, text/event-stream"),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"e2e\",\"version\":\"0\"}}}");
        assertEquals(401, bad);
    }

    @Test
    void teamKbAclHidesSreNotesFromPayments() {
        McpSyncClient sre = McpSupport.http(stack.httpPort, alex);
        McpSyncClient payments = McpSupport.http(stack.httpPort, pat);
        try {
            String visible = McpSupport.call(sre, "kb_search", Map.of("query", "SRE Redis pool notes maxTotal", "limit", 5));
            assertTrue(visible.toLowerCase(Locale.ROOT).contains("sre"), visible);
            String hidden = McpSupport.call(payments, "kb_search", Map.of("query", "SRE Redis pool notes maxTotal", "limit", 5));
            assertFalse(hidden.contains("Internal SRE notes"), hidden);
            assertFalse(hidden.contains("\"title\" : \"SRE Redis pool notes\""), hidden);
            String runbook = McpSupport.call(payments, "kb_search", Map.of("query", "checkout-api latency runbook", "limit", 5));
            assertTrue(runbook.toLowerCase(Locale.ROOT).contains("runbook") || runbook.contains("Redis"), runbook);
        } finally {
            McpSupport.close(sre);
            McpSupport.close(payments);
        }
    }

    @Test
    void piiIsRedactedOnHttp() {
        McpSyncClient client = McpSupport.http(stack.httpPort, alex);
        try {
            String history = McpSupport.call(client, "get_channel_history", Map.of("channel", "inc-4821", "sinceMinutes", 180));
            assertFalse(history.contains("alex@lumencart.test"), history);
            assertTrue(history.contains("[redacted-email]"), history);
            String tickets = McpSupport.call(client, "search_tickets", Map.of("service", "checkout-api", "sinceMinutes", 180));
            assertFalse(tickets.contains("pat@lumencart.test"), tickets);
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void auditRowsAreWrittenToPostgres() throws Exception {
        McpSyncClient client = McpSupport.http(stack.httpPort, alex);
        try {
            McpSupport.call(client, "list_connectors", Map.of());
        } finally {
            McpSupport.close(client);
        }
        try (Connection connection = DriverManager.getConnection(stack.postgresJdbc(), "oncalllens", "oncalllens");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT COUNT(*) FROM audit_log WHERE tool='list_connectors'")) {
            assertTrue(rs.next());
            assertTrue(rs.getInt(1) >= 1, "expected audit rows for list_connectors");
        }
    }

    @Test
    void writeToolStaysPendingUntilAnotherUserApproves() {
        HttpJson.send("DELETE", stack.wiremockUrl() + "/__admin/requests",
                Map.of("Accept", "application/json"), null);
        McpSyncClient requester = McpSupport.http(stack.httpPort, alex);
        String pendingId;
        try {
            String preview = McpSupport.call(requester, "acknowledge_alert",
                    Map.of("provider", "pagerduty", "alertId", "PINC4821"));
            assertTrue(preview.contains("pending"), preview);
            assertTrue(preview.contains("pendingActionId"), preview);
            pendingId = extract(preview, "pendingActionId");
            String requests = HttpJson.get(stack.wiremockUrl() + "/__admin/requests");
            assertFalse(requests.contains("\"method\" : \"PUT\"") && requests.contains("/incidents/PINC4821"),
                    "vendor write happened before approval: " + requests);
        } finally {
            McpSupport.close(requester);
        }

        McpSyncClient self = McpSupport.http(stack.httpPort, alex);
        try {
            McpSchema.CallToolResult denied = McpSupport.callRaw(self, "approve_action", Map.of("id", pendingId));
            assertTrue(Boolean.TRUE.equals(denied.isError()) || McpSupport.text(denied).toLowerCase(Locale.ROOT).contains("different"),
                    McpSupport.text(denied));
        } finally {
            McpSupport.close(self);
        }

        McpSyncClient approver = McpSupport.http(stack.httpPort, sam);
        try {
            String approved = McpSupport.call(approver, "approve_action", Map.of("id", pendingId));
            assertTrue(approved.contains("approved") || approved.contains("\"ok\""), approved);
        } finally {
            McpSupport.close(approver);
        }

        String verify = """
                {
                  "method": "PUT",
                  "urlPath": "/incidents/PINC4821"
                }
                """;
        String countJson = HttpJson.post(stack.wiremockUrl() + "/__admin/requests/count", verify);
        assertTrue(countJson.contains("\"count\" : 1") || countJson.contains("\"count\":1") || countJson.contains("\"count\": 1"),
                "expected exactly one PagerDuty acknowledge, got " + countJson);
    }

    private static String extract(String json, String key) {
        String needle = "\"" + key + "\"";
        int idx = json.indexOf(needle);
        if (idx < 0) {
            throw new AssertionError("missing " + key + " in " + json);
        }
        int colon = json.indexOf(':', idx);
        int first = json.indexOf('"', colon + 1);
        int second = json.indexOf('"', first + 1);
        return json.substring(first + 1, second);
    }
}
