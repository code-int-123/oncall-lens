package io.oncalllens.e2e;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

final class ScenarioSeeder {
    private final E2eStack stack;
    private final ScenarioClock clock;

    ScenarioSeeder(E2eStack stack) {
        this.stack = stack;
        this.clock = stack.clock;
    }

    void seed() {
        seedOpenSearch();
        seedInflux();
        seedLoki();
        seedTempo();
        seedWireMock();
        waitForPrometheus();
        waitForTempo();
        waitForLoki();
    }

    String createGrafanaToken() {
        String grafana = stack.grafanaUrl();
        String auth = HttpJson.basic("admin", "admin");
        String created = HttpJson.post(grafana + "/api/serviceaccounts",
                Map.of("Authorization", auth, "Content-Type", "application/json", "Accept", "application/json"),
                "{\"name\":\"oncall-lens-e2e\",\"role\":\"Admin\",\"isDisabled\":false}");
        String id = extractNumber(created, "\"id\"");
        String tokenJson = HttpJson.post(grafana + "/api/serviceaccounts/" + id + "/tokens",
                Map.of("Authorization", auth, "Content-Type", "application/json", "Accept", "application/json"),
                "{\"name\":\"e2e\"}");
        String token = extractString(tokenJson, "key");
        if (token.isBlank()) {
            throw new IllegalStateException("Grafana service account token missing: " + tokenJson);
        }
        return token;
    }

    private void seedOpenSearch() {
        String base = stack.searchUrl();
        HttpJson.put(base + "/metrics-checkout", """
                {
                  "mappings": {
                    "properties": {
                      "@timestamp": { "type": "date" },
                      "service": { "type": "keyword" },
                      "metric.name": { "type": "keyword" },
                      "metric.value": { "type": "float" }
                    }
                  }
                }
                """);
        HttpJson.put(base + "/logs-checkout", """
                {
                  "mappings": {
                    "properties": {
                      "@timestamp": { "type": "date" },
                      "service": { "type": "keyword" },
                      "message": { "type": "text" }
                    }
                  }
                }
                """);
        StringBuilder bulk = new StringBuilder();
        Instant cursor = clock.now.minusSeconds(90 * 60);
        int i = 0;
        while (!cursor.isAfter(clock.now)) {
            double value = cursor.isBefore(clock.spikeAt) ? 120.0 + (i % 5) : 2400.0;
            bulk.append("{\"index\":{\"_index\":\"metrics-checkout\"}}\n");
            bulk.append("{\"@timestamp\":\"").append(clock.iso(cursor))
                    .append("\",\"service\":\"checkout-api\",\"metric.name\":\"checkout_latency_ms\",\"metric.value\":")
                    .append(value).append("}\n");
            cursor = cursor.plusSeconds(60);
            i++;
        }
        HttpJson.post(base + "/_bulk?refresh=true",
                Map.of("Content-Type", "application/x-ndjson"),
                bulk.toString());
        HttpJson.post(base + "/logs-checkout/_doc?refresh=true", """
                {"@timestamp":"%s","service":"checkout-api","message":"RedisTimeoutException after checkout-api 2.14.0 deploy"}
                """.formatted(clock.iso(clock.errorAt)));
    }

    private void seedInflux() {
        StringBuilder lines = new StringBuilder();
        Instant cursor = clock.now.minusSeconds(90 * 60);
        int i = 0;
        while (!cursor.isAfter(clock.now)) {
            double value = cursor.isBefore(clock.spikeAt) ? 118.0 + (i % 4) : 2400.0;
            lines.append("checkout_latency,service=checkout-api value=")
                    .append(value)
                    .append(" ")
                    .append(cursor.getEpochSecond() * 1_000_000_000L)
                    .append('\n');
            cursor = cursor.plusSeconds(60);
            i++;
        }
        HttpJson.post(stack.influxUrl() + "/api/v2/write?org=lumencart&bucket=metrics&precision=ns",
                Map.of("Authorization", "Token e2e-influx-token", "Content-Type", "text/plain; charset=utf-8"),
                lines.toString());
    }

    private void seedLoki() {
        String nsError = clock.errorAt.getEpochSecond() + "000000000";
        String nsNow = clock.now.getEpochSecond() + "000000000";
        HttpJson.post(stack.lokiUrl() + "/loki/api/v1/push", """
                {
                  "streams": [
                    {
                      "stream": { "service": "checkout-api", "job": "checkout-api" },
                      "values": [
                        ["%s", "ERROR RedisTimeoutException: timeout waiting for idle object"],
                        ["%s", "ERROR checkout-api payment authorize failed after 2.14.0 deploy"]
                      ]
                    }
                  ]
                }
                """.formatted(nsError, nsNow));
    }

    private void seedTempo() {
        long start = clock.errorAt.toEpochMilli() * 1_000_000L;
        long end = start + 2_400_000_000L;
        HttpJson.post(stack.tempo.getHost().equals("localhost")
                        ? "http://127.0.0.1:" + stack.tempo.getMappedPort(4318) + "/v1/traces"
                        : "http://" + stack.tempo.getHost() + ":" + stack.tempo.getMappedPort(4318) + "/v1/traces",
                """
                {
                  "resourceSpans": [
                    {
                      "resource": { "attributes": [ { "key": "service.name", "value": { "stringValue": "checkout-api" } } ] },
                      "scopeSpans": [
                        {
                          "spans": [
                            {
                              "traceId": "%s",
                              "spanId": "00f067aa0ba902b7",
                              "name": "POST /checkout",
                              "kind": 2,
                              "startTimeUnixNano": "%d",
                              "endTimeUnixNano": "%d",
                              "status": { "code": 2, "message": "RedisTimeoutException" }
                            }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """.formatted(ScenarioClock.TRACE_ID, start, end));
    }

    private void waitForPrometheus() {
        HttpJson.waitUntil("Prometheus scrape of checkout-api", Duration.ofSeconds(45), () -> {
            String latency = HttpJson.get(stack.prometheusUrl()
                    + "/api/v1/query?query=" + java.net.URLEncoder.encode("checkout_latency_ms{service=\"checkout-api\"}", java.nio.charset.StandardCharsets.UTF_8));
            String rate = HttpJson.get(stack.prometheusUrl()
                    + "/api/v1/query?query=" + java.net.URLEncoder.encode(
                    "avg(rate(http_requests_total{service=\"checkout-api\"}[5m]))", java.nio.charset.StandardCharsets.UTF_8));
            return latency.contains("checkout_latency_ms") && latency.contains("2400")
                    && rate.contains("\"result\":[{") && !rate.contains("\"result\":[]");
        });
    }

    private void waitForLoki() {
        HttpJson.waitUntil("Loki checkout-api logs", Duration.ofSeconds(45), () -> {
            String body = HttpJson.get(stack.lokiUrl()
                    + "/loki/api/v1/query_range?query="
                    + java.net.URLEncoder.encode("{service=\"checkout-api\"}", java.nio.charset.StandardCharsets.UTF_8)
                    + "&limit=50");
            return body.contains("RedisTimeoutException");
        });
    }

    private void waitForTempo() {
        // Tempo's time-bounded search can miss a trace whose span is older than
        // query_ingesters_until while the blocklist has not exposed the flushed
        // block. The unbounded search is what the product merges in that case.
        HttpJson.waitUntil("Tempo search " + ScenarioClock.TRACE_ID, Duration.ofSeconds(45), () -> {
            String search = HttpJson.get(stack.tempoUrl() + "/api/search?q="
                    + java.net.URLEncoder.encode("{ resource.service.name=\"checkout-api\" }", java.nio.charset.StandardCharsets.UTF_8)
                    + "&limit=5");
            return search.contains(ScenarioClock.TRACE_ID) && search.contains("\"durationMs\":2400");
        });
    }

    private void seedWireMock() {
        String admin = stack.wiremockUrl() + "/__admin/mappings";
        HttpJson.post(stack.wiremockUrl() + "/__admin/reset", "{}");
        mapping(admin, "GET", "/incidents", null, pagerDutyIncidents());
        mapping(admin, "GET", "/incidents/" + ScenarioClock.INCIDENT_ID, null, pagerDutyIncident());
        mapping(admin, "GET", "/incidents/" + ScenarioClock.INCIDENT_ID + "/notes", null, pagerDutyNotes());
        mapping(admin, "GET", "/incidents/" + ScenarioClock.INCIDENT_ID + "/log_entries", null, pagerDutyLogs());
        mapping(admin, "PUT", "/incidents/" + ScenarioClock.INCIDENT_ID, null,
                "{\"incident\":{\"id\":\"PINC4821\",\"status\":\"acknowledged\"}}");
        mapping(admin, "POST", "/incidents/" + ScenarioClock.INCIDENT_ID + "/notes", null,
                "{\"note\":{\"id\":\"N1\",\"content\":\"acked\"}}");

        mapping(admin, "GET", "/v2/alerts", null, opsgenieAlerts());
        mapping(admin, "GET", "/v2/alerts/og-991", null, "{\"data\":" + opsgenieAlert() + "}");
        mapping(admin, "GET", "/v2/alerts/og-991/logs", null, "{\"data\":[{\"log\":\"paged payments\",\"type\":\"acknowledge\",\"createdAt\":\""
                + clock.iso(clock.alertAt) + "\",\"owner\":\"sam\"}]}");
        mapping(admin, "POST", "/v2/alerts/og-991/acknowledge", null, "{\"result\":\"ok\"}");

        mapping(admin, "GET", "/api/0/organizations/lumencart/issues/", null, sentryIssues());
        mapping(admin, "GET", "/api/v1/monitor", null, datadogMonitors());
        mapping(admin, "POST", "/api/v2/logs/events/search", null, datadogLogs());
        mapping(admin, "GET", "/api/v1/query", null, datadogQuery());
        mapping(admin, "GET", "/api/v1/events", null, datadogEvents());

        mapping(admin, "GET", "/rest/api/3/search/jql", null, jiraSearch());
        mapping(admin, "GET", "/rest/api/2/search", null, jiraSearch());
        mapping(admin, "POST", "/rest/api/2/issue/JSM-331/comment", null, "{\"id\":\"1001\"}");

        mapping(admin, "GET", "/api/v2/search.json", null, zendeskSearch());
        mapping(admin, "PUT", "/api/v2/tickets/18421.json", null, "{\"ticket\":{\"id\":18421}}");

        mapping(admin, "GET", "/api/conversations.list", null, slackChannels());
        mapping(admin, "GET", "/api/conversations.history", null, slackHistory());
        mapping(admin, "POST", "/api/oauth.v2.access", null,
                "{\"ok\":true,\"access_token\":\"xoxb-e2e-refreshed\",\"refresh_token\":\"slack-refresh\",\"expires_in\":3600}");
        mapping(admin, "POST", "/oauth/token", null,
                "{\"access_token\":\"oauth-e2e-token\",\"refresh_token\":\"oauth-refresh\",\"expires_in\":3600}");

        mapping(admin, "GET", "/wiki/rest/api/content/search", null, confluenceSearch());

        mapping(admin, "GET", "/api/now/table/incident", null, serviceNowIncidents());
        mapping(admin, "GET", "/api/now/table/change_request", null, serviceNowChanges());
        mapping(admin, "GET", "/api/now/table/cmdb_ci", null, serviceNowCmdb());
        mapping(admin, "PATCH", "/api/now/table/incident/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", null,
                "{\"result\":{\"sys_id\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\"}}");

        mapping(admin, "GET", "/repos/lumencart/checkout-api/deployments", null, githubDeployments());
        mapping(admin, "GET", "/repos/lumencart/checkout-api/releases", null, githubReleases());
        mapping(admin, "GET", "/repos/lumencart/checkout-api/pulls", null, githubPulls());
        mapping(admin, "GET", "/repos/lumencart/checkout-api/actions/runs", null, githubActions());

        mapping(admin, "GET", "/api/v1/applications", null, argoApps());

        mapping(admin, "POST", "/", "com.amazonaws.cloudtrail.v20131101.CloudTrail_20131101.LookupEvents", cloudTrail());
        mapping(admin, "GET", "/subscriptions/00000000-0000-0000-0000-000000000001/providers/Microsoft.Insights/eventtypes/management/values",
                null, azureActivity());
    }

    private void mapping(String admin, String method, String path, String amzTarget, String body) {
        String target = amzTarget == null ? "" : """
                ,"headers": { "X-Amz-Target": { "equalTo": "%s" } }
                """.formatted(amzTarget);
        String json = """
                {
                  "request": {
                    "method": "%s",
                    "urlPath": "%s"
                    %s
                  },
                  "response": {
                    "status": 200,
                    "headers": { "Content-Type": "application/json" },
                    "jsonBody": %s
                  }
                }
                """.formatted(method, path, target, body);
        HttpJson.post(admin, json);
    }

    private String pagerDutyIncidents() {
        return """
                {"incidents":[%s]}
                """.formatted(pagerDutyIncidentObject());
    }

    private String pagerDutyIncident() {
        return """
                {"incident":%s}
                """.formatted(pagerDutyIncidentObject());
    }

    private String pagerDutyIncidentObject() {
        return """
                {
                  "id": "PINC4821",
                  "incident_number": 4821,
                  "title": "checkout-api p99 latency above 2s",
                  "status": "triggered",
                  "urgency": "high",
                  "created_at": "%s",
                  "html_url": "https://pagerduty.lumencart.test/incidents/PINC4821",
                  "service": { "summary": "checkout-api" },
                  "assignments": [ { "assignee": { "summary": "alex" } } ]
                }
                """.formatted(clock.iso(clock.alertAt));
    }

    private String pagerDutyNotes() {
        return """
                {"notes":[{"id":"N0","content":"Investigating Redis pool after 2.14.0 deploy. Reporter alex@lumencart.test"}]}
                """;
    }

    private String pagerDutyLogs() {
        return """
                {"log_entries":[{"id":"L1","type":"trigger_log_entry","summary":"Triggered through the API","created_at":"%s","agent":{"summary":"datadog"}}]}
                """.formatted(clock.iso(clock.alertAt));
    }

    private String opsgenieAlert() {
        return """
                {
                  "id": "og-991",
                  "tinyId": "991",
                  "message": "checkout-api timeout rate elevated",
                  "status": "open",
                  "priority": "P2",
                  "createdAt": "%s",
                  "source": "checkout-api",
                  "details": { "service": "checkout-api" }
                }
                """.formatted(clock.iso(clock.alertAt.plusSeconds(30)));
    }

    private String opsgenieAlerts() {
        return "{\"data\":[" + opsgenieAlert() + "]}";
    }

    private String sentryIssues() {
        return """
                [{
                  "id": "1842",
                  "shortId": "CHECKOUT-1842",
                  "title": "RedisTimeoutException: timeout waiting for idle object",
                  "culprit": "PaymentAuthorizer.authorize",
                  "count": "186",
                  "lastSeen": "%s",
                  "permalink": "https://sentry.lumencart.test/issues/1842",
                  "project": { "slug": "checkout-api" },
                  "metadata": { "type": "RedisTimeoutException" }
                }]
                """.formatted(clock.iso(clock.errorAt));
    }

    private String datadogMonitors() {
        return """
                [{
                  "id": 2201,
                  "name": "checkout-api error rate above 10 percent",
                  "type": "metric alert",
                  "overall_state": "Alert",
                  "overall_state_modified": "%s",
                  "tags": ["service:checkout-api", "env:prod"]
                }]
                """.formatted(clock.iso(clock.alertAt));
    }

    private String datadogLogs() {
        return """
                {"data":[{"id":"dd-log-1","attributes":{"timestamp":"%s","service":"checkout-api","status":"error","message":"RedisTimeoutException in PaymentAuthorizer"}}]}
                """.formatted(clock.iso(clock.errorAt));
    }

    private String datadogQuery() {
        long ms = clock.spikeAt.toEpochMilli();
        return """
                {"series":[{"metric":"trace.http.request.duration","pointlist":[[%d,120.0],[%d,2400.0]]}]}
                """.formatted(clock.deployAt.toEpochMilli(), ms);
    }

    private String datadogEvents() {
        return """
                {"events":[{"id": 9001, "title": "Deploy checkout-api 2.14.0", "text": "Reduced Redis pool maxTotal from 50 to 8", "date_happened": %d, "host": "checkout-api", "tags": ["source:deploy", "service:checkout-api"]}]}
                """.formatted(clock.epoch(clock.deployAt));
    }

    private String jiraSearch() {
        return """
                {"issues":[{"key":"JSM-331","fields":{"summary":"INC: checkout-api latency and payment timeouts","status":{"name":"In Progress"},"priority":{"name":"Highest"},"updated":"%s","labels":["checkout-api"],"description":"Linked to PINC4821 after 2.14.0 deploy"}}]}
                """.formatted(clock.iso(clock.ticketAt));
    }

    private String zendeskSearch() {
        return """
                {"results":[{"id":18421,"subject":"checkout-api spinner after Pay","status":"open","priority":"high","updated_at":"%s","url":"https://lumencart.zendesk.test/api/v2/tickets/18421.json","description":"Customer cannot complete checkout on checkout-api. Contact pat@lumencart.test"}]}
                """.formatted(clock.iso(clock.ticketAt.plusSeconds(60)));
    }

    private String slackChannels() {
        return """
                {"ok":true,"channels":[{"id":"C4821","name":"inc-4821"}]}
                """;
    }

    private String slackHistory() {
        return """
                {"ok":true,"messages":[
                  {"user":"alex","text":"PINC4821 firing. checkout-api p99 > 2s after 2.14.0.","ts":"%s"},
                  {"user":"sam","text":"Page alex@lumencart.test and roll back Redis pool. Phone 415-555-0142.","ts":"%s"}
                ]}
                """.formatted(clock.slackTs(clock.slackAt), clock.slackTs(clock.slackAt.plusSeconds(90)));
    }

    private String confluenceSearch() {
        return """
                {"results":[{"id":"9001","title":"checkout-api latency runbook","_links":{"webui":"/spaces/OPS/pages/9001"},"space":{"key":"OPS"},"body":{"storage":{"value":"<p>Inspect Redis pool wait time and maxTotal after a checkout-api deploy.</p>"}}}]}
                """;
    }

    private String serviceNowIncidents() {
        return """
                {"result":[{
                  "sys_id":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                  "number":"INC0010001",
                  "short_description":"checkout-api p99 latency above 2s",
                  "priority":{"display_value":"1 - Critical","value":"1"},
                  "state":{"display_value":"In Progress","value":"2"},
                  "opened_at":"%s",
                  "sys_updated_on":"%s",
                  "cmdb_ci":{"display_value":"checkout-api","value":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"},
                  "assigned_to":{"display_value":"Alex Rivera","value":"cccccccccccccccccccccccccccccccc"},
                  "caller_id":{"display_value":"Sam Okoye","value":"dddddddddddddddddddddddddddddddd"},
                  "work_notes":"Investigating Redis pool saturation after the 2.14.0 deploy.",
                  "comments":"Customer checkout spinning after Pay.",
                  "description":"Checkout latency and payment timeouts."
                }]}
                """.formatted(clock.snow(clock.alertAt), clock.snow(clock.ticketAt));
    }

    private String serviceNowChanges() {
        return """
                {"result":[{
                  "sys_id":"eeeeeeeeeeeeeeeeeeeeeeeeeeeeeeee",
                  "number":"CHG0032140",
                  "short_description":"checkout-api 2.14.0: reduced Redis pool maxTotal from 50 to 8",
                  "type":{"display_value":"Normal","value":"normal"},
                  "start_date":"%s",
                  "sys_updated_on":"%s",
                  "cmdb_ci":{"display_value":"checkout-api","value":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"},
                  "requested_by":{"display_value":"ci-bot","value":"ffffffffffffffffffffffffffffffff"}
                }]}
                """.formatted(clock.snow(clock.deployAt), clock.snow(clock.deployAt.plusSeconds(300)));
    }

    private String serviceNowCmdb() {
        return """
                {"result":[{
                  "sys_id":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                  "name":"checkout-api",
                  "sys_class_name":"cmdb_ci_appl",
                  "operational_status":{"display_value":"Operational","value":"1"},
                  "short_description":"LumenCart checkout service",
                  "ip_address":"10.0.12.21",
                  "fqdn":"checkout-api.lumencart.test"
                }]}
                """;
    }

    private String githubDeployments() {
        return """
                [{"id": 501, "environment": "prod", "ref": "v2.14.0", "description": "checkout-api 2.14.0 bad deploy", "created_at": "%s", "url": "https://api.github.test/repos/lumencart/checkout-api/deployments/501", "creator": {"login": "ci-bot"}}]
                """.formatted(clock.iso(clock.deployAt));
    }

    private String githubReleases() {
        return """
                [{"id": 77, "tag_name": "v2.14.0", "name": "checkout-api 2.14.0", "published_at": "%s", "html_url": "https://github.test/lumencart/checkout-api/releases/v2.14.0", "author": {"login": "ci-bot"}}]
                """.formatted(clock.iso(clock.deployAt));
    }

    private String githubPulls() {
        return """
                [{"number": 214, "title": "checkout-api reduce Redis pool", "body": "Drop maxTotal to 8", "merged_at": "%s", "html_url": "https://github.test/lumencart/checkout-api/pull/214", "user": {"login": "ci-bot"}}]
                """.formatted(clock.iso(clock.deployAt.minusSeconds(600)));
    }

    private String githubActions() {
        return """
                {"workflow_runs":[{"id": 8801, "name": "deploy-checkout-api", "status": "completed", "conclusion": "success", "head_branch": "main", "display_title": "checkout-api 2.14.0", "updated_at": "%s", "created_at": "%s", "html_url": "https://github.test/lumencart/checkout-api/actions/runs/8801", "actor": {"login": "ci-bot"}}]}
                """.formatted(clock.iso(clock.deployAt), clock.iso(clock.deployAt.minusSeconds(120)));
    }

    private String argoApps() {
        return """
                {"items":[{"metadata":{"name":"checkout-api"},"spec":{"destination":{"namespace":"checkout"}},"status":{"health":{"status":"Degraded"},"sync":{"status":"Synced"},"reconciledAt":"%s","history":[{"id": 12, "revision": "2.14.0", "deployedAt": "%s"}]}}]}
                """.formatted(clock.iso(clock.deployAt.plusSeconds(60)), clock.iso(clock.deployAt));
    }

    private String cloudTrail() {
        return """
                {"Events":[{"EventId":"ct-2140","EventName":"UpdateFunctionCode","EventTime":"%s","Username":"ci-bot","Resources":[{"ResourceName":"checkout-api"}]}]}
                """.formatted(clock.iso(clock.deployAt));
    }

    private String azureActivity() {
        return """
                {"value":[{"eventDataId":"az-2140","correlationId":"az-2140","eventTimestamp":"%s","resourceId":"/subscriptions/00000000-0000-0000-0000-000000000001/resourceGroups/lumencart/providers/Microsoft.Web/sites/checkout-api","resourceGroupName":"lumencart","operationName":{"value":"Microsoft.Web/sites/publish","localizedValue":"Publish checkout-api"},"status":{"value":"Succeeded"}}]}
                """.formatted(clock.iso(clock.deployAt));
    }

    private static String extractNumber(String json, String key) {
        int idx = json.indexOf(key);
        if (idx < 0) {
            throw new IllegalStateException("Missing " + key + " in " + json);
        }
        int colon = json.indexOf(':', idx);
        int i = colon + 1;
        while (i < json.length() && !Character.isDigit(json.charAt(i))) {
            i++;
        }
        int j = i;
        while (j < json.length() && Character.isDigit(json.charAt(j))) {
            j++;
        }
        return json.substring(i, j);
    }

    private static String extractString(String json, String key) {
        String needle = "\"" + key + "\"";
        int idx = json.indexOf(needle);
        if (idx < 0) {
            return "";
        }
        int colon = json.indexOf(':', idx);
        int first = json.indexOf('"', colon + 1);
        int second = json.indexOf('"', first + 1);
        return json.substring(first + 1, second);
    }
}
