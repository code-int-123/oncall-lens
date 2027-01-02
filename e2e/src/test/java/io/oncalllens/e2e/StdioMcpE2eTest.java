package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.TestInstance;

import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("stdio")
@Tag("stack")
@ResourceLock("e2e-stack")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class StdioMcpE2eTest {
    private static final List<String> READ_TOOLS = List.of(
            "list_connectors", "list_active_alerts", "get_incident", "search_tickets", "get_recent_errors",
            "get_metrics_snapshot", "list_metrics_sources", "query_metrics", "list_metric_series", "list_metric_labels",
            "detect_metric_anomalies", "query_metric_logs", "get_channel_history", "correlate_incident", "lookup_cmdb_ci",
            "kb_search", "kb_ingest", "generate_incident_report", "list_change_sources", "what_changed", "search_traces",
            "get_trace", "suggest_root_causes", "generate_postmortem", "bot_follow_up"
    );

    private E2eStack stack;
    private McpSyncClient client;

    @BeforeAll
    void start() {
        stack = E2eStack.get();
        client = McpSupport.stdio(stack.stdioConfig, true);
    }

    @AfterAll
    void stop() {
        McpSupport.close(client);
    }

    @Test
    void listsReadAndWriteTools() {
        List<String> names = McpSupport.toolNames(client);
        for (String tool : READ_TOOLS) {
            assertTrue(names.contains(tool), "missing tool " + tool + " in " + names);
        }
        assertTrue(names.contains("acknowledge_alert"));
        assertTrue(names.contains("approve_action"));
    }

    @Test
    void everyReadToolReturnsStackData() {
        assertContains(call("list_connectors", Map.of()), "pagerduty", "grafana", "servicenow");
        assertContains(call("list_active_alerts", Map.of("service", "checkout-api", "sinceMinutes", 180)),
                "checkout-api", "PINC4821");
        assertContains(call("get_incident", Map.of("id", "PINC4821", "provider", "pagerduty")),
                "checkout-api", "Redis");
        assertContains(call("search_tickets", Map.of("service", "checkout-api", "sinceMinutes", 180)),
                "JSM-331", "checkout-api");
        assertContains(call("get_recent_errors", Map.of("service", "checkout-api", "windowMinutes", 120)),
                "RedisTimeoutException");
        assertContains(call("get_metrics_snapshot", Map.of("service", "checkout-api", "windowMinutes", 60)),
                "checkout-api");
        assertContains(call("list_metrics_sources", Map.of()), "prometheus", "influx", "opensearch");
        assertContains(call("query_metrics", Map.of(
                "source", "prometheus",
                "query", "checkout_latency_ms{service=\"checkout-api\"}",
                "kind", "instant")), "2400");
        assertContains(call("query_metrics", Map.of(
                "source", "influx",
                "query", "from(bucket: \"metrics\") |> range(start: -2h) |> filter(fn: (r) => r.service == \"checkout-api\")",
                "kind", "range")), "checkout");
        assertContains(call("query_metrics", Map.of(
                "source", "opensearch",
                "query", "service:checkout-api",
                "kind", "range",
                "step", "1m")), "samples", "checkout-api");
        assertContains(call("list_metric_series", Map.of("source", "prometheus", "match", "checkout_latency_ms")),
                "checkout");
        assertContains(call("list_metric_labels", Map.of("source", "prometheus")), "service");
        assertContains(call("detect_metric_anomalies", Map.of(
                "source", "opensearch",
                "service", "checkout-api",
                "incidentAt", stack.clock.iso(stack.clock.alertAt),
                "windowMinutes", 90)), "anomal");
        assertContains(call("query_metric_logs", Map.of(
                "source", "opensearch",
                "query", "RedisTimeoutException",
                "service", "checkout-api",
                "windowMinutes", 120)), "RedisTimeoutException");
        assertContains(call("get_channel_history", Map.of("channel", "inc-4821", "sinceMinutes", 180)),
                "PINC4821", "checkout-api");
        assertContains(call("correlate_incident", Map.of(
                "service", "checkout-api",
                "windowMinutes", 90,
                "incidentId", "PINC4821",
                "channel", "inc-4821")), "checkout-api");
        assertContains(call("lookup_cmdb_ci", Map.of("query", "checkout-api")), "checkout-api");
        assertContains(call("kb_ingest", Map.of()), "chunk");
        assertContains(call("kb_search", Map.of("query", "checkout-api latency Redis pool", "limit", 5)),
                "runbook");
        assertContains(call("list_change_sources", Map.of()), "github", "argocd", "tempo");
        assertContains(call("search_traces", Map.of("service", "checkout-api", "windowMinutes", 120, "limit", 10)),
                "checkout-api", "2400");
        String traces = call("search_traces", Map.of("service", "checkout-api", "windowMinutes", 180, "limit", 5));
        String traceId = traces.contains(ScenarioClock.TRACE_ID) ? ScenarioClock.TRACE_ID : ScenarioClock.TRACE_ID;
        assertContains(call("get_trace", Map.of("traceId", traceId)), ScenarioClock.TRACE_ID);
        assertContains(call("suggest_root_causes", Map.of(
                "service", "checkout-api",
                "incidentId", "PINC4821",
                "windowMinutes", 90)), "checkout-api");
    }

    @Test
    void whatChangedFindsTheBadDeploy() {
        String body = call("what_changed", Map.of("service", "checkout-api", "windowMinutes", 180));
        assertContains(body, "2.14.0");
        assertTrue(body.toLowerCase(Locale.ROOT).contains("deploy")
                || body.contains("github")
                || body.contains("Argo"), body);
    }

    @Test
    void knowledgeBaseReturnsTheRunbook() {
        String body = call("kb_search", Map.of("query", "checkout-api Redis pool maxTotal runbook", "limit", 5));
        assertContains(body, "Redis");
        assertTrue(body.toLowerCase(Locale.ROOT).contains("runbook") || body.contains("maxTotal"), body);
    }

    @Test
    void incidentReportTimelineKeepsDeploySpikeAlertAndTicketInOrder() throws Exception {
        String body = call("generate_incident_report", Map.of(
                "incidentId", "PINC4821",
                "service", "checkout-api",
                "windowMinutes", 90,
                "channel", "inc-4821",
                "format", "json"));
        Files.createDirectories(E2ePaths.workDir());
        Files.writeString(E2ePaths.workDir().resolve("sample-incident-report.json"), body);
        String markdown = call("generate_incident_report", Map.of(
                "incidentId", "PINC4821",
                "service", "checkout-api",
                "windowMinutes", 90,
                "channel", "inc-4821",
                "format", "markdown"));
        Files.writeString(E2ePaths.workDir().resolve("sample-incident-report.md"), unwrapReportBody(markdown));

        int timelineAt = markdown.indexOf("## Timeline");
        assertTrue(timelineAt >= 0, "report missing Timeline section: " + markdown);
        String timeline = markdown.substring(timelineAt).toLowerCase(Locale.ROOT);
        int deploy = indexOfAny(timeline, "2.14.0", "chg0032140", "github deployment", "argo cd sync");
        int spike = indexOfAny(timeline, "metric_anomaly");
        int alert = indexOfAny(timeline, "[alert]");
        int ticket = indexOfAny(timeline, "[ticket]");
        assertTrue(deploy >= 0, "timeline missing deploy: " + markdown);
        assertTrue(spike >= 0, "timeline missing spike: " + markdown);
        assertTrue(alert >= 0, "timeline missing alert: " + markdown);
        assertTrue(ticket >= 0, "timeline missing ticket: " + markdown);
        assertTrue(deploy < spike, "deploy should precede spike");
        assertTrue(deploy < alert, "deploy should precede alert");
        assertTrue(spike < ticket, "spike should precede ticket");
        assertTrue(alert < ticket, "alert should precede ticket");
    }

    @Test
    @Tag("oauth")
    void oauthRefreshUsesWireMockTokenEndpoint() throws Exception {
        stack.resetOauthStore();
        HttpJson.send("DELETE", stack.wiremockUrl() + "/__admin/requests",
                Map.of("Accept", "application/json"), null);
        McpSyncClient oauth = McpSupport.stdio(stack.oauthConfig, true);
        try {
            String history = McpSupport.call(oauth, "get_channel_history", Map.of("channel", "inc-4821", "sinceMinutes", 180));
            assertContains(history, "PINC4821");
            String countJson = HttpJson.post(stack.wiremockUrl() + "/__admin/requests/count", """
                    {
                      "method": "POST",
                      "urlPath": "/api/oauth.v2.access"
                    }
                    """);
            assertTrue(countJson.contains("\"count\" : 1") || countJson.contains("\"count\":1") || countJson.contains("\"count\": 1"),
                    "expected exactly one Slack token refresh, got " + countJson);
            String requests = HttpJson.get(stack.wiremockUrl() + "/__admin/requests");
            assertTrue(requests.contains("xoxb-e2e-refreshed"),
                    "Slack call did not use the refreshed token: " + requests);
        } finally {
            McpSupport.close(oauth);
        }
    }

    private String call(String tool, Map<String, Object> args) {
        return McpSupport.call(client, tool, args);
    }

    private static void assertContains(String body, String... needles) {
        String hay = body.toLowerCase(Locale.ROOT);
        for (String needle : needles) {
            assertTrue(hay.contains(needle.toLowerCase(Locale.ROOT)), "expected '" + needle + "' in: " + body);
        }
    }

    private static String unwrapReportBody(String toolText) {
        int bodyAt = toolText.indexOf("\"body\"");
        if (bodyAt < 0) {
            return toolText;
        }
        int colon = toolText.indexOf(':', bodyAt);
        int first = toolText.indexOf('"', colon + 1);
        if (first < 0) {
            return toolText;
        }
        StringBuilder out = new StringBuilder();
        boolean escape = false;
        for (int i = first + 1; i < toolText.length(); i++) {
            char ch = toolText.charAt(i);
            if (escape) {
                out.append(switch (ch) {
                    case 'n' -> '\n';
                    case 't' -> '\t';
                    case '"' -> '"';
                    case '\\' -> '\\';
                    default -> ch;
                });
                escape = false;
            } else if (ch == '\\') {
                escape = true;
            } else if (ch == '"') {
                break;
            } else {
                out.append(ch);
            }
        }
        return out.length() == 0 ? toolText : out.toString();
    }

    private static int indexOfAny(String hay, String... needles) {
        int best = -1;
        for (String needle : needles) {
            int idx = hay.indexOf(needle.toLowerCase(Locale.ROOT));
            if (idx >= 0 && (best < 0 || idx < best)) {
                best = idx;
            }
        }
        return best;
    }
}
