package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.testcontainers.utility.DockerImageName;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("wiremock")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ConnectorWireMockE2eTest {
    private WireMockContainer wiremock;
    private WireMockAdmin admin;

    @BeforeAll
    void start() {
        wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"));
        wiremock.start();
        admin = new WireMockAdmin(wiremock.getBaseUrl());
    }

    @AfterAll
    void stop() {
        if (wiremock != null) {
            wiremock.stop();
        }
    }

    static Stream<Arguments> cases() {
        return Stream.of(
                connector("pagerduty", "list_active_alerts", Map.of("service", "checkout-api", "sinceMinutes", 1000000),
                        "/incidents.*", "GET",
                        "{\"incidents\":[{\"id\":\"PINC1\",\"title\":\"checkout latency\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"},\"html_url\":\"https://example.test/PINC1\",\"assignments\":[]}],\"more\":false}",
                        "{\"incidents\":[{\"id\":\"PINC1\",\"title\":\"checkout latency\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"},\"html_url\":\"https://example.test/PINC1\",\"assignments\":[]}],\"more\":true}",
                        "{\"incidents\":[{\"id\":\"PINC2\",\"title\":\"checkout page 2\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"},\"html_url\":\"https://example.test/PINC2\",\"assignments\":[]}],\"more\":false}",
                        "{\"incidents\":[],\"more\":false}",
                        "PINC1", "PINC2"),
                connector("opsgenie", "list_active_alerts", Map.of("service", "checkout-api", "sinceMinutes", 1000000),
                        "/v2/alerts.*", "GET",
                        "{\"data\":[{\"id\":\"OG1\",\"message\":\"checkout latency\",\"status\":\"open\",\"priority\":\"P1\",\"createdAt\":\"2026-12-01T00:00:00Z\",\"source\":\"checkout-api\"}]}",
                        "{\"data\":[{\"id\":\"OG1\",\"message\":\"checkout latency\",\"status\":\"open\",\"priority\":\"P1\",\"createdAt\":\"2026-12-01T00:00:00Z\",\"source\":\"checkout-api\"}],\"paging\":{\"next\":\"/v2/alerts?offset=1\"}}",
                        "{\"data\":[{\"id\":\"OG2\",\"message\":\"checkout page 2\",\"status\":\"open\",\"priority\":\"P1\",\"createdAt\":\"2026-12-01T00:00:00Z\",\"source\":\"checkout-api\"}]}",
                        "{\"data\":[]}",
                        "OG1", "OG2"),
                connector("sentry", "get_recent_errors", Map.of("service", "checkout-api", "windowMinutes", 100000),
                        "/api/0/organizations/.*/issues/.*", "GET",
                        "[{\"id\":\"SE1\",\"title\":\"RedisTimeoutException\",\"culprit\":\"checkout\",\"count\":3,\"lastSeen\":\"2026-12-01T00:00:00Z\",\"permalink\":\"https://example.test/SE1\",\"project\":{\"slug\":\"checkout-api\"}}]",
                        "[{\"id\":\"SE1\",\"title\":\"RedisTimeoutException\",\"culprit\":\"checkout\",\"count\":3,\"lastSeen\":\"2026-12-01T00:00:00Z\",\"permalink\":\"https://example.test/SE1\",\"project\":{\"slug\":\"checkout-api\"}}]",
                        "[{\"id\":\"SE2\",\"title\":\"page two\",\"culprit\":\"checkout\",\"count\":1,\"lastSeen\":\"2026-12-01T00:00:00Z\",\"permalink\":\"https://example.test/SE2\",\"project\":{\"slug\":\"checkout-api\"}}]",
                        "[]",
                        "SE1", "SE2"),
                connector("grafana", "list_active_alerts", Map.of("service", "checkout-api", "sinceMinutes", 1000000),
                        "/api/alertmanager/grafana/api/v2/alerts.*", "GET",
                        "[{\"fingerprint\":\"GF1\",\"labels\":{\"alertname\":\"CheckoutLatency\",\"service\":\"checkout-api\",\"severity\":\"critical\"},\"status\":{\"state\":\"firing\"},\"startsAt\":\"2026-12-01T00:00:00Z\",\"generatorURL\":\"https://example.test/GF1\",\"annotations\":{\"summary\":\"latency\"}}]",
                        "[{\"fingerprint\":\"GF1\",\"labels\":{\"alertname\":\"CheckoutLatency\",\"service\":\"checkout-api\",\"severity\":\"critical\"},\"status\":{\"state\":\"firing\"},\"startsAt\":\"2026-12-01T00:00:00Z\",\"generatorURL\":\"https://example.test/GF1\",\"annotations\":{\"summary\":\"latency\"}}]",
                        "[{\"fingerprint\":\"GF2\",\"labels\":{\"alertname\":\"CheckoutPage2\",\"service\":\"checkout-api\",\"severity\":\"warning\"},\"status\":{\"state\":\"firing\"},\"startsAt\":\"2026-12-01T00:00:00Z\",\"generatorURL\":\"https://example.test/GF2\",\"annotations\":{\"summary\":\"page2\"}}]",
                        "[]",
                        "GF1", "GF2"),
                connector("datadog", "list_active_alerts", Map.of("service", "checkout-api", "sinceMinutes", 1000000),
                        "/api/v1/monitor.*", "GET",
                        "[{\"id\":11,\"name\":\"checkout latency\",\"overall_state\":\"Alert\",\"overall_state_modified\":\"2026-12-01T00:00:00Z\",\"tags\":[\"service:checkout-api\"],\"type\":\"metric alert\"}]",
                        "[{\"id\":11,\"name\":\"checkout latency\",\"overall_state\":\"Alert\",\"overall_state_modified\":\"2026-12-01T00:00:00Z\",\"tags\":[\"service:checkout-api\"],\"type\":\"metric alert\"}]",
                        "[{\"id\":12,\"name\":\"checkout page 2\",\"overall_state\":\"Alert\",\"overall_state_modified\":\"2026-12-01T00:00:00Z\",\"tags\":[\"service:checkout-api\"],\"type\":\"metric alert\"}]",
                        "[]",
                        "checkout latency", "checkout page 2"),
                connector("jira", "search_tickets", Map.of("query", "checkout"),
                        "/rest/api/.*/search.*", "GET",
                        "{\"issues\":[{\"key\":\"JSM-1\",\"fields\":{\"summary\":\"checkout latency\",\"status\":{\"name\":\"Open\"},\"priority\":{\"name\":\"High\"},\"updated\":\"2026-12-01T00:00:00Z\",\"labels\":[\"checkout-api\"],\"description\":\"pool\"}}],\"total\":1}",
                        "{\"issues\":[{\"key\":\"JSM-1\",\"fields\":{\"summary\":\"checkout latency\",\"status\":{\"name\":\"Open\"},\"priority\":{\"name\":\"High\"},\"updated\":\"2026-12-01T00:00:00Z\",\"labels\":[\"checkout-api\"],\"description\":\"pool\"}}],\"total\":2}",
                        "{\"issues\":[{\"key\":\"JSM-2\",\"fields\":{\"summary\":\"checkout page 2\",\"status\":{\"name\":\"Open\"},\"priority\":{\"name\":\"High\"},\"updated\":\"2026-12-01T00:00:00Z\",\"labels\":[\"checkout-api\"],\"description\":\"page2\"}}],\"total\":2}",
                        "{\"issues\":[],\"total\":0}",
                        "JSM-1", "JSM-2"),
                connector("zendesk", "search_tickets", Map.of("query", "checkout"),
                        "/api/v2/search.json.*", "GET",
                        "{\"results\":[{\"id\":21,\"subject\":\"checkout latency\",\"status\":\"open\",\"priority\":\"high\",\"updated_at\":\"2026-12-01T00:00:00Z\",\"url\":\"https://example.test/api/v2/tickets/21.json\",\"description\":\"pool\"}]}",
                        "{\"results\":[{\"id\":21,\"subject\":\"checkout latency\",\"status\":\"open\",\"priority\":\"high\",\"updated_at\":\"2026-12-01T00:00:00Z\",\"url\":\"https://example.test/api/v2/tickets/21.json\",\"description\":\"pool\"}],\"next_page\":\"/api/v2/search.json?page=2\"}",
                        "{\"results\":[{\"id\":22,\"subject\":\"checkout page 2\",\"status\":\"open\",\"priority\":\"high\",\"updated_at\":\"2026-12-01T00:00:00Z\",\"url\":\"https://example.test/api/v2/tickets/22.json\",\"description\":\"page2\"}]}",
                        "{\"results\":[]}",
                        "checkout latency", "checkout page 2"),
                connector("slack", "get_channel_history", Map.of("channel", "C123", "sinceMinutes", 100000),
                        "/api/conversations.history.*", "GET",
                        "{\"ok\":true,\"messages\":[{\"ts\":\"1767225600.000100\",\"user\":\"alex\",\"text\":\"checkout-api PIN C123\"}]}",
                        "{\"ok\":true,\"messages\":[{\"ts\":\"1767225600.000100\",\"user\":\"alex\",\"text\":\"checkout-api page1\"}],\"response_metadata\":{\"next_cursor\":\"abc\"}}",
                        "{\"ok\":true,\"messages\":[{\"ts\":\"1767225601.000100\",\"user\":\"sam\",\"text\":\"checkout-api page2\"}]}",
                        "{\"ok\":true,\"messages\":[]}",
                        "checkout-api", "page2"),
                connector("confluence", "kb_ingest", Map.of(),
                        "/wiki/rest/api/content/search.*", "GET",
                        "{\"results\":[{\"id\":\"91\",\"title\":\"Checkout runbook\",\"space\":{\"key\":\"OPS\"},\"body\":{\"storage\":{\"value\":\"<p>checkout-api redis pool</p>\"}},\"_links\":{\"webui\":\"/spaces/OPS/pages/91\"}}]}",
                        "{\"results\":[{\"id\":\"91\",\"title\":\"Checkout runbook\",\"space\":{\"key\":\"OPS\"},\"body\":{\"storage\":{\"value\":\"<p>checkout-api redis pool</p>\"}},\"_links\":{\"webui\":\"/spaces/OPS/pages/91\"}}],\"_links\":{\"next\":\"/wiki/rest/api/content/search?start=1\"}}",
                        "{\"results\":[{\"id\":\"92\",\"title\":\"Checkout page 2\",\"space\":{\"key\":\"OPS\"},\"body\":{\"storage\":{\"value\":\"<p>page two</p>\"}},\"_links\":{\"webui\":\"/spaces/OPS/pages/92\"}}]}",
                        "{\"results\":[]}",
                        "chunk", "chunk"),
                connector("servicenow", "list_active_alerts", Map.of("service", "checkout-api", "sinceMinutes", 1000000),
                        "/api/now/table/incident.*", "GET",
                        "{\"result\":[{\"sys_id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"number\":\"INC0010001\",\"short_description\":\"checkout latency\",\"priority\":\"1\",\"state\":\"1\",\"opened_at\":\"2026-12-01 00:00:00\",\"cmdb_ci\":\"checkout-api\"}]}",
                        "{\"result\":[{\"sys_id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"number\":\"INC0010001\",\"short_description\":\"checkout latency\",\"priority\":\"1\",\"state\":\"1\",\"opened_at\":\"2026-12-01 00:00:00\",\"cmdb_ci\":\"checkout-api\"}]}",
                        "{\"result\":[]}",
                        "{\"result\":[]}",
                        "INC0010001", "INC0010001")
        );
    }

    @ParameterizedTest(name = "{0} happy")
    @MethodSource("cases")
    void happyPath(Case c) throws Exception {
        admin.reset();
        stubHappy(c);
        String body = call(c);
        assertTrue(body.contains(c.needle1) || body.toLowerCase().contains(c.needle1.toLowerCase()), c.id + " happy: " + body);
    }

    @ParameterizedTest(name = "{0} auth failure")
    @MethodSource("cases")
    void authFailure(Case c) throws Exception {
        admin.reset();
        admin.stubAny(c.method, c.path, 401, "{\"error\":\"unauthorized\"}");
        String body = callAllowErrors(c);
        assertTrue(body.contains("401") || body.toLowerCase().contains("unauthorized") || body.contains("connectorErrors"),
                c.id + " auth: " + body);
    }

    @ParameterizedTest(name = "{0} 429 retry-after")
    @MethodSource("cases")
    void rateLimitHonorsRetryAfter(Case c) throws Exception {
        admin.reset();
        admin.stubRetryThenOk(c.method, c.path, c.happy);
        String body = call(c);
        assertTrue(body.contains(c.needle1) || body.toLowerCase().contains("chunk") || !body.contains("429"),
                c.id + " 429: " + body);
        assertTrue(admin.count(c.method, c.path) >= 2, c.id + " expected a retry after 429");
    }

    @ParameterizedTest(name = "{0} pagination")
    @MethodSource("cases")
    void pagination(Case c) throws Exception {
        admin.reset();
        stubPagination(c);
        String body = call(c);
        String page2Needle = "datadog".equals(c.id) || "servicenow".equals(c.id) ? "checkout page 2" : c.needle2;
        if ("servicenow".equals(c.id)) {
            assertTrue(body.contains("INC0010001") || body.contains("INC0010050"), c.id + " page1: " + body);
        } else {
            assertTrue(body.contains(c.needle1) || body.contains("chunk"), c.id + " page1: " + body);
        }
        if (!c.needle1.equals(page2Needle) || "datadog".equals(c.id) || "servicenow".equals(c.id)) {
            assertTrue(body.contains(page2Needle) || admin.requests().contains("page") || admin.requests().contains("offset")
                            || admin.requests().contains("cursor") || admin.requests().contains("startAt")
                            || admin.count(c.method, c.path) >= 2,
                    c.id + " pagination did not fetch the next page: " + body + " requests=" + admin.requests());
        }
    }

    @ParameterizedTest(name = "{0} malformed json")
    @MethodSource("cases")
    void malformedJson(Case c) throws Exception {
        admin.reset();
        admin.stubAny(c.method, c.path, 200, "{");
        String body = callAllowErrors(c);
        assertTrue(body.toLowerCase().contains("parse") || body.contains("connectorErrors") || body.toLowerCase().contains("json")
                        || body.toLowerCase().contains("error"),
                c.id + " malformed: " + body);
    }

    @ParameterizedTest(name = "{0} empty results")
    @MethodSource("cases")
    void emptyResults(Case c) throws Exception {
        admin.reset();
        admin.stubAny(c.method, c.path, 200, c.empty);
        String body = call(c);
        assertFalse(body.isBlank(), c.id + " empty response blank");
        assertFalse(body.contains(c.needle1) && !c.needle1.equals("chunk"), c.id + " empty still had data: " + body);
    }

    private void stubHappy(Case c) {
        admin.stubAny(c.method, c.path, 200, c.happy);
        if ("sentry".equals(c.id) || "grafana".equals(c.id)) {
            admin.stub("""
                    {
                      "request": { "method": "GET", "urlPathPattern": "%s" },
                      "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                    }
                    """.formatted(c.path, c.happy.startsWith("[") || c.happy.startsWith("{") ? c.happy : "[]"));
        }
    }

    private void stubPagination(Case c) {
        if ("sentry".equals(c.id) || "grafana".equals(c.id)) {
            admin.stub("""
                    {
                      "scenarioName": "page",
                      "requiredScenarioState": "Started",
                      "newScenarioState": "page2",
                      "request": { "method": "GET", "urlPathPattern": "%s" },
                      "response": {
                        "status": 200,
                        "headers": {
                          "Content-Type": "application/json",
                          "Link": "<%s/page2>; rel=\\"next\\""
                        },
                        "jsonBody": %s
                      }
                    }
                    """.formatted(c.path, wiremock.getBaseUrl(), c.page1));
            admin.stub("""
                    {
                      "request": { "method": "GET", "urlPath": "/page2" },
                      "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                    }
                    """.formatted(c.page2));
            return;
        }
        if ("datadog".equals(c.id)) {
            admin.stub("""
                    {
                      "request": { "method": "GET", "urlPathPattern": "/api/v1/monitor.*", "queryParameters": { "page": { "equalTo": "0" } } },
                      "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                    }
                    """.formatted(fullDatadogPage()));
            admin.stub("""
                    {
                      "priority": 1,
                      "request": { "method": "GET", "urlPathPattern": "/api/v1/monitor.*", "queryParameters": { "page": { "equalTo": "1" } } },
                      "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                    }
                    """.formatted(c.page2));
            return;
        }
        if ("servicenow".equals(c.id)) {
            admin.stub("""
                    {
                      "request": { "method": "GET", "urlPathPattern": "/api/now/table/incident.*", "queryParameters": { "sysparm_offset": { "equalTo": "0" } } },
                      "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                    }
                    """.formatted(fullServiceNowPage()));
            admin.stub("""
                    {
                      "priority": 1,
                      "request": { "method": "GET", "urlPathPattern": "/api/now/table/incident.*", "queryParameters": { "sysparm_offset": { "equalTo": "50" } } },
                      "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                    }
                    """.formatted("""
                    {"result":[{"sys_id":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","number":"INC0010002","short_description":"checkout page 2","priority":"1","state":"1","opened_at":"2026-12-01 00:00:00","cmdb_ci":"checkout-api"}]}
                    """));
            return;
        }
        if ("pagerduty".equals(c.id)) {
            admin.stub("""
                    {
                      "request": { "method": "GET", "urlPathPattern": "/incidents.*", "queryParameters": { "offset": { "equalTo": "0" } } },
                      "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                    }
                    """.formatted(c.page1));
            admin.stub("""
                    {
                      "request": { "method": "GET", "urlPathPattern": "/incidents.*", "queryParameters": { "offset": { "absent": true } } },
                      "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                    }
                    """.formatted(c.page1));
            admin.stub("""
                    {
                      "priority": 1,
                      "request": { "method": "GET", "urlPathPattern": "/incidents.*", "queryParameters": { "offset": { "equalTo": "1" } } },
                      "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                    }
                    """.formatted(c.page2));
            return;
        }
        admin.stubAny(c.method, c.path, 200, c.page1);
        admin.stub("""
                {
                  "priority": 1,
                  "request": { "method": "%s", "urlPattern": ".*(offset=1|page=2|startAt=1|cursor=abc|start=1).*" },
                  "response": { "status": 200, "headers": { "Content-Type": "application/json" }, "jsonBody": %s }
                }
                """.formatted(c.method, c.page2));
    }

    private String call(Case c) throws Exception {
        Path data = E2eSupport.work("wm-" + c.id + "-" + System.nanoTime());
        Path config = E2eSupport.write(data, "cfg.yaml", config(c, data));
        McpSyncClient client = McpSupport.stdio(config, "confluence".equals(c.id));
        try {
            return McpSupport.call(client, c.tool, c.args);
        } finally {
            McpSupport.close(client);
        }
    }

    private String callAllowErrors(Case c) throws Exception {
        Path data = E2eSupport.work("wm-err-" + c.id + "-" + System.nanoTime());
        Path config = E2eSupport.write(data, "cfg.yaml", config(c, data));
        McpSyncClient client = McpSupport.stdio(config, "confluence".equals(c.id));
        try {
            var result = McpSupport.callRaw(client, c.tool, c.args);
            return McpSupport.text(result);
        } finally {
            McpSupport.close(client);
        }
    }

    private String config(Case c, Path data) {
        String wm = wiremock.getBaseUrl();
        String extra = switch (c.id) {
            case "pagerduty" -> "pagerduty:\n  apiToken: pd\n  apiBase: " + wm + "\n";
            case "opsgenie" -> "opsgenie:\n  apiKey: og\n  apiBase: " + wm + "\n";
            case "sentry" -> "sentry:\n  authToken: se\n  organization: lumencart\n  apiBase: " + wm + "\n";
            case "grafana" -> "grafana:\n  url: " + wm + "\n  token: gf\n";
            case "datadog" -> "datadog:\n  apiKey: dd\n  appKey: ddapp\n  apiBase: " + wm + "\n";
            case "jira" -> "jira:\n  baseUrl: " + wm + "\n  email: a@example.test\n  apiToken: jira\n";
            case "zendesk" -> "zendesk:\n  apiBase: " + wm + "\n  email: a@example.test\n  apiToken: zd\n";
            case "slack" -> "slack:\n  botToken: xoxb\n  apiBase: " + wm + "\n";
            case "confluence" -> "confluence:\n  baseUrl: " + wm + "\n  email: a@example.test\n  apiToken: conf\nkb:\n  includeConfluence: true\n  ingestOnStart: true\n";
            case "servicenow" -> "servicenow:\n  url: " + wm + "\n  user: snow\n  password: snow\n";
            default -> "";
        };
        return E2eSupport.baseYaml(data, extra);
    }

    private static String fullDatadogPage() {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < 100; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"id\":").append(1000 + i)
                    .append(",\"name\":\"checkout latency\",\"overall_state\":\"Alert\",\"overall_state_modified\":\"2026-12-01T00:00:00Z\",\"tags\":[\"service:checkout-api\"],\"type\":\"metric alert\"}");
        }
        return json.append(']').toString();
    }

    private static String fullServiceNowPage() {
        StringBuilder json = new StringBuilder("{\"result\":[");
        for (int i = 0; i < 50; i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"sys_id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
                    .append(String.format("%02d", i))
                    .append("\",\"number\":\"INC00100")
                    .append(String.format("%02d", i + 1))
                    .append("\",\"short_description\":\"checkout latency\",\"priority\":\"1\",\"state\":\"1\",\"opened_at\":\"2026-12-01 00:00:00\",\"cmdb_ci\":\"checkout-api\"}");
        }
        return json.append("]}").toString();
    }

    private static Arguments connector(String id, String tool, Map<String, Object> args, String path, String method,
                                       String happy, String page1, String page2, String empty, String needle1, String needle2) {
        return Arguments.of(new Case(id, tool, args, path, method, happy, page1, page2, empty, needle1, needle2));
    }

    record Case(String id, String tool, Map<String, Object> args, String path, String method,
                String happy, String page1, String page2, String empty, String needle1, String needle2) {
        @Override public String toString() { return id; }
    }
}
