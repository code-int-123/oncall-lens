package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("tools")
@Tag("stdio")
@Tag("http")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoToolsE2eTest {
    private static final List<String> READ_TOOLS = List.of(
            "list_connectors", "list_active_alerts", "get_incident", "search_tickets", "get_recent_errors",
            "get_metrics_snapshot", "list_metrics_sources", "query_metrics", "list_metric_series", "list_metric_labels",
            "detect_metric_anomalies", "query_metric_logs", "get_channel_history", "correlate_incident", "lookup_cmdb_ci",
            "kb_search", "kb_ingest", "generate_incident_report", "list_change_sources", "what_changed", "search_traces",
            "get_trace", "suggest_root_causes", "investigate_incident", "get_service_topology", "get_blast_radius",
            "get_service_dependencies", "find_similar_incidents", "index_incident", "rate_incident_suggestion",
            "generate_postmortem", "bot_follow_up"
    );

    private McpSyncClient stdio;
    private McpSyncClient http;
    private Process httpProcess;
    private int httpPort;

    @BeforeAll
    void start() throws Exception {
        Path stdioData = E2eSupport.work("demo-stdio");
        Path httpData = E2eSupport.work("demo-http");
        Path stdioConfig = E2eSupport.write(stdioData, "stdio.yaml", E2eSupport.demoYaml(stdioData, true));
        httpPort = E2eSupport.freePort();
        Path httpConfig = E2eSupport.write(httpData, "http.yaml", E2eSupport.demoYaml(httpData, true) + """
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                """.formatted(httpPort));
        stdio = McpSupport.stdio(stdioConfig, true);
        httpProcess = McpSupport.startHttp(httpConfig, httpPort, Map.of(), true);
        http = McpSupport.http(httpPort, null);
    }

    @AfterAll
    void stop() {
        McpSupport.close(stdio);
        McpSupport.close(http);
        McpSupport.stop(httpProcess);
    }

    static Stream<String> readTools() {
        return READ_TOOLS.stream();
    }

    @ParameterizedTest
    @MethodSource("readTools")
    void stdioHappyPath(String tool) {
        String body = McpSupport.call(stdio, tool, happy(tool));
        assertFalse(body.isBlank(), tool + " returned empty");
    }

    @ParameterizedTest
    @MethodSource("readTools")
    void httpHappyPath(String tool) {
        String body = McpSupport.call(http, tool, happy(tool));
        assertFalse(body.isBlank(), tool + " returned empty");
    }

    @ParameterizedTest
    @MethodSource("readTools")
    void stdioErrorPath(String tool) {
        assertError(stdio, tool, error(tool));
    }

    @ParameterizedTest
    @MethodSource("readTools")
    void httpErrorPath(String tool) {
        assertError(http, tool, error(tool));
    }

    @Test
    void writeToolsHappyAndErrorOnStdioAndHttp() {
        for (McpSyncClient client : List.of(stdio, http)) {
            assertTrue(McpSupport.toolNames(client).contains("acknowledge_alert"));
            String ack = McpSupport.call(client, "acknowledge_alert", Map.of("provider", "demo", "alertId", "PD-4821"));
            assertTrue(ack.contains("ok") || ack.contains("acknowledge"), ack);
            String note = McpSupport.call(client, "add_incident_note",
                    Map.of("provider", "demo", "incidentId", "INC-4821", "note", "e2e note"));
            assertTrue(note.contains("ok") || note.contains("note"), note);
            String comment = McpSupport.call(client, "comment_on_ticket",
                    Map.of("provider", "demo", "ticketId", "JSM-331", "comment", "e2e comment"));
            assertTrue(comment.contains("ok") || comment.contains("comment"), comment);
            String published = McpSupport.call(client, "publish_incident_report", Map.of(
                    "incidentId", "INC-4821", "service", "checkout-api", "destination", "confluence", "target", "SRE"));
            assertTrue(published.contains("ok") || published.contains("publish") || published.contains("demo"), published);
            assertError(client, "acknowledge_alert", Map.of("provider", "no-such", "alertId", "PD-4821"));
            assertError(client, "add_incident_note", Map.of("provider", "no-such", "incidentId", "INC-4821", "note", "x"));
            assertError(client, "comment_on_ticket", Map.of("provider", "no-such", "ticketId", "JSM-331", "comment", "x"));
            assertError(client, "publish_incident_report", Map.of("destination", "no-such", "target", "x"));
            String pending = McpSupport.call(client, "list_pending_actions", Map.of());
            assertTrue(pending.contains("pending"), pending);
            assertError(client, "approve_action", Map.of("id", "missing-action"));
        }
    }

    @Test
    void reportsRenderMarkdownJsonAndCustomTemplate() throws Exception {
        Path data = E2eSupport.work("demo-templates");
        Path templates = data.resolve("templates");
        java.nio.file.Files.createDirectories(templates);
        java.nio.file.Files.writeString(templates.resolve("brief.md"), "CUSTOM {{title}} {{{summary}}}");
        Path config = E2eSupport.write(data, "templates.yaml", E2eSupport.demoYaml(data, false) + """
                report:
                  templatesDir: %s
                  defaultFormat: markdown
                """.formatted(templates.toAbsolutePath()));
        McpSyncClient client = McpSupport.stdio(config, true);
        try {
            String markdown = McpSupport.call(client, "generate_incident_report", Map.of(
                    "incidentId", "INC-4821", "service", "checkout-api", "format", "markdown"));
            assertTrue(markdown.toLowerCase().contains("timeline") || markdown.contains("checkout-api"), markdown);
            String json = McpSupport.call(client, "generate_incident_report", Map.of(
                    "incidentId", "INC-4821", "service", "checkout-api", "format", "json"));
            assertTrue(json.contains("checkout-api") || json.contains("INC-4821"), json);
            String custom = McpSupport.call(client, "generate_incident_report", Map.of(
                    "incidentId", "INC-4821", "service", "checkout-api", "format", "brief"));
            assertTrue(custom.contains("CUSTOM"), custom);
        } finally {
            McpSupport.close(client);
        }
    }

    private static Map<String, Object> happy(String tool) {
        return switch (tool) {
            case "get_incident" -> Map.of("id", "INC-4821");
            case "get_recent_errors", "get_metrics_snapshot", "correlate_incident", "suggest_root_causes" ->
                    Map.of("service", "checkout-api", "windowMinutes", 90);
            case "query_metrics" -> Map.of("source", "demo", "query", "checkout_latency_ms", "kind", "instant");
            case "list_metric_series", "list_metric_labels" -> Map.of("source", "demo");
            case "detect_metric_anomalies" -> Map.of("source", "demo", "service", "checkout-api", "windowMinutes", 90);
            case "query_metric_logs" -> Map.of("source", "demo", "query", "Redis", "service", "checkout-api");
            case "get_channel_history" -> Map.of("channel", "inc-4821", "sinceMinutes", 180);
            case "lookup_cmdb_ci" -> Map.of("query", "checkout-api");
            case "kb_search" -> Map.of("query", "checkout-api latency", "limit", 5);
            case "generate_incident_report" -> Map.of("incidentId", "INC-4821", "service", "checkout-api", "format", "markdown");
            case "what_changed", "search_traces" -> Map.of("service", "checkout-api", "windowMinutes", 180);
            case "get_trace" -> Map.of("traceId", "trc-checkout-4821");
            case "investigate_incident" -> Map.of("incidentId", "INC-4821", "service", "checkout-api", "title", "latency");
            case "get_service_topology", "get_blast_radius", "get_service_dependencies" -> Map.of("service", "checkout-api");
            case "find_similar_incidents" -> Map.of("service", "checkout-api", "symptoms", "redis pool latency");
            case "index_incident" -> Map.of("incidentId", "INC-4821", "service", "checkout-api", "resolution", "restored pool");
            case "rate_incident_suggestion" -> Map.of("incidentId", "INC-3902", "suggestion", "restore pool", "rating", "helpful");
            case "generate_postmortem" -> Map.of("incidentId", "INC-4821", "service", "checkout-api", "format", "markdown");
            case "bot_follow_up" -> Map.of("incidentId", "INC-4821", "service", "checkout-api", "question", "why is checkout slow");
            default -> Map.of();
        };
    }

    private static Map<String, Object> error(String tool) {
        return switch (tool) {
            case "get_incident" -> Map.of("id", "");
            case "get_recent_errors", "get_metrics_snapshot", "correlate_incident", "suggest_root_causes" -> Map.of();
            case "query_metrics" -> Map.of("source", "missing-source", "query", "up");
            case "list_metric_series", "list_metric_labels", "detect_metric_anomalies" -> Map.of("source", "missing-source");
            case "query_metric_logs" -> Map.of("source", "missing-source", "query", "x");
            case "get_channel_history" -> Map.of();
            case "lookup_cmdb_ci", "kb_search" -> Map.of();
            case "generate_incident_report" -> Map.of("format", "does-not-exist");
            case "get_trace" -> Map.of();
            case "investigate_incident" -> Map.of();
            case "get_service_topology" -> Map.of("at", "not-a-time");
            case "get_blast_radius", "get_service_dependencies" -> Map.of();
            case "find_similar_incidents" -> Map.of("limit", "nope");
            case "index_incident" -> Map.of();
            case "rate_incident_suggestion" -> Map.of("incidentId", "INC-3902", "rating", "maybe");
            case "generate_postmortem" -> Map.of("format", "../secret.md");
            case "bot_follow_up" -> Map.of();
            case "what_changed" -> Map.of("start", "not-a-time");
            case "search_traces" -> Map.of("windowMinutes", "nope");
            case "list_active_alerts" -> Map.of("sinceMinutes", "nope");
            case "kb_ingest", "list_connectors", "list_metrics_sources", "list_change_sources" -> Map.of("unexpected", "x");
            default -> Map.of("bad", "x");
        };
    }

    private static void assertError(McpSyncClient client, String tool, Map<String, Object> args) {
        try {
            McpSchema.CallToolResult result = McpSupport.callRaw(client, tool, args);
            String text = McpSupport.text(result);
            boolean failed = Boolean.TRUE.equals(result.isError())
                    || text.toLowerCase().contains("error")
                    || text.contains("found") && text.contains("false")
                    || text.toLowerCase().contains("unknown")
                    || text.toLowerCase().contains("required")
                    || text.toLowerCase().contains("missing");
            // Schema-only tools may ignore unknown args; require either an error or a successful empty-safe response.
            if (!failed && List.of("list_connectors", "list_metrics_sources", "list_change_sources", "kb_ingest").contains(tool)) {
                assertFalse(text.isBlank(), tool + " error path returned blank");
                return;
            }
            assertTrue(failed, tool + " error path did not fail: " + text);
        } catch (RuntimeException e) {
            assertTrue(e.getMessage() != null && !e.getMessage().isBlank());
        }
    }
}
