package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("security")
@Tag("http")
@Tag("stdio")
@ResourceLock("e2e-stack")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SecurityMatrixE2eTest {
    private E2eStack stack;
    private Process http;
    private int httpPort;
    private String alex;
    private String sam;
    private String pat;

    @BeforeAll
    void start() throws Exception {
        stack = E2eStack.get();
        httpPort = E2eSupport.freePort();
        Path data = E2eSupport.work("security-http");
        String yaml = Files.readString(stack.httpConfig).replace("port: " + stack.httpPort, "port: " + httpPort)
                .replace(stack.httpData.toAbsolutePath().toString(), data.toAbsolutePath().toString());
        Path config = E2eSupport.write(data, "http.yaml", yaml);
        http = McpSupport.startHttp(config, httpPort);
        alex = stack.passwordToken("alex", "alex-e2e-pass");
        sam = stack.passwordToken("sam", "sam-e2e-pass");
        pat = stack.passwordToken("pat", "pat-e2e-pass");
    }

    @AfterAll
    void stop() {
        McpSupport.stop(http);
    }

    @Test
    void stdioLeavesEmailVisibleWhenRedactionIsOff() {
        McpSyncClient client = McpSupport.stdio(stack.stdioConfig, true);
        try {
            String history = McpSupport.call(client, "get_channel_history", Map.of("channel", "inc-4821", "sinceMinutes", 180));
            assertTrue(history.contains("alex@lumencart.test") || history.contains("PINC4821"), history);
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void httpRedactsEmailWhenRedactionIsOn() {
        McpSyncClient client = McpSupport.http(httpPort, alex);
        try {
            String history = McpSupport.call(client, "get_channel_history", Map.of("channel", "inc-4821", "sinceMinutes", 180));
            assertFalse(history.contains("alex@lumencart.test"), history);
            assertTrue(history.contains("[redacted-email]"), history);
        } finally {
            McpSupport.close(client);
        }
    }

    @Test
    void aclHidesSreNotesFromPaymentsTeam() {
        McpSyncClient sre = McpSupport.http(httpPort, alex);
        McpSyncClient payments = McpSupport.http(httpPort, pat);
        try {
            String visible = McpSupport.call(sre, "kb_search", Map.of("query", "SRE Redis pool notes maxTotal", "limit", 5));
            assertTrue(visible.toLowerCase(Locale.ROOT).contains("sre") || visible.contains("maxTotal"), visible);
            String hidden = McpSupport.call(payments, "kb_search", Map.of("query", "SRE Redis pool notes maxTotal", "limit", 5));
            assertFalse(hidden.contains("Internal SRE notes"), hidden);
        } finally {
            McpSupport.close(sre);
            McpSupport.close(payments);
        }
    }

    @Test
    void auditLogRecordsToolUserAndStatus() throws Exception {
        McpSyncClient client = McpSupport.http(httpPort, alex);
        try {
            McpSupport.call(client, "list_connectors", Map.of());
        } finally {
            McpSupport.close(client);
        }
        try (var connection = java.sql.DriverManager.getConnection(stack.postgresJdbc(), "oncalllens", "oncalllens");
             var statement = connection.createStatement();
             var rs = statement.executeQuery(
                     "SELECT username, tool, status FROM audit_log WHERE tool='list_connectors' ORDER BY id DESC LIMIT 1")) {
            assertTrue(rs.next(), "audit row missing");
            assertTrue(rs.getString("tool").equals("list_connectors"));
            assertTrue(rs.getString("status").equals("ok") || rs.getString("status").equals("error"));
            assertFalse(rs.getString("username").isBlank());
        }
    }

    @Test
    void sameUserCannotApproveWhenSelfApproveIsOff() {
        McpSyncClient requester = McpSupport.http(httpPort, alex);
        String pendingId;
        try {
            String preview = McpSupport.call(requester, "add_incident_note",
                    Map.of("provider", "pagerduty", "incidentId", "PINC4821", "note", "security matrix"));
            pendingId = extract(preview, "pendingActionId");
        } finally {
            McpSupport.close(requester);
        }
        McpSyncClient self = McpSupport.http(httpPort, alex);
        try {
            McpSchema.CallToolResult denied = McpSupport.callRaw(self, "approve_action", Map.of("id", pendingId));
            assertTrue(Boolean.TRUE.equals(denied.isError())
                            || McpSupport.text(denied).toLowerCase(Locale.ROOT).contains("different"),
                    McpSupport.text(denied));
        } finally {
            McpSupport.close(self);
        }
        McpSyncClient other = McpSupport.http(httpPort, sam);
        try {
            String approved = McpSupport.call(other, "approve_action", Map.of("id", pendingId));
            assertTrue(approved.contains("approved") || approved.contains("ok"), approved);
        } finally {
            McpSupport.close(other);
        }
    }

    @Test
    void expiredApprovalIsRejected() throws Exception {
        Path data = E2eSupport.work("approval-expiry");
        int port = E2eSupport.freePort();
        Path config = E2eSupport.write(data, "expiry.yaml", E2eSupport.demoYaml(data, true) + """
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                security:
                  approvals:
                    required: true
                    allowSelfApprove: true
                    expiryMinutes: 1
                """.formatted(port));
        Process server = McpSupport.startHttp(config, port, Map.of(), true);
        McpSyncClient client = McpSupport.http(port, null);
        try {
            String preview = McpSupport.call(client, "acknowledge_alert", Map.of("provider", "demo", "alertId", "PD-4821"));
            String id = extract(preview, "pendingActionId");
            Thread.sleep(65_000);
            McpSchema.CallToolResult expired = McpSupport.callRaw(client, "approve_action", Map.of("id", id));
            assertTrue(Boolean.TRUE.equals(expired.isError())
                            || McpSupport.text(expired).toLowerCase(Locale.ROOT).contains("expired"),
                    McpSupport.text(expired));
        } finally {
            McpSupport.close(client);
            McpSupport.stop(server);
        }
    }

    private static String extract(String json, String key) {
        String needle = "\"" + key + "\"";
        int idx = json.indexOf(needle);
        int colon = json.indexOf(':', idx);
        int first = json.indexOf('"', colon + 1);
        int second = json.indexOf('"', first + 1);
        return json.substring(first + 1, second);
    }
}
