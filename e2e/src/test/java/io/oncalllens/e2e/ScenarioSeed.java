package io.oncalllens.e2e;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

final class ScenarioSeed {
    private final ScenarioWorld world;

    ScenarioSeed(ScenarioWorld world) {
        this.world = world;
    }

    void healthyBackends(String service) {
        Instant now = Instant.now();
        for (int i = 20; i >= 0; i--) {
            double value = i > 5 ? 120.0 : 1800.0;
            world.indexMetric(service, "latency_ms", value, now.minusSeconds(i * 60L));
        }
    }

    void pagerDuty(String incidentId, String title, String service, String createdAt) {
        String incident = """
                {"id":"%s","incident_number":1,"title":%s,"status":"triggered","urgency":"high",
                "created_at":"%s","html_url":"https://pagerduty.example.test/%s","service":{"summary":"%s"},
                "assignments":[{"assignee":{"summary":"alex"}}]}
                """.formatted(incidentId, ScenarioWorld.jsonString(title), createdAt, incidentId, service);
        world.admin.stubGet("/incidents", 200, "{\"incidents\":[" + incident + "],\"more\":false}");
        world.admin.stubGet("/incidents/" + incidentId, 200, "{\"incident\":" + incident + "}");
        world.admin.stubGet("/incidents/" + incidentId + "/notes", 200, "{\"notes\":[]}");
        world.admin.stubGet("/incidents/" + incidentId + "/log_entries", 200, "{\"log_entries\":[]}");
    }

    void opsgenie(String id, String title, String service, String createdAt) {
        String alert = """
                {"id":"%s","tinyId":"1","message":%s,"status":"open","priority":"P2","createdAt":"%s",
                "source":"%s","details":{"service":"%s"}}
                """.formatted(id, ScenarioWorld.jsonString(title), createdAt, service, service);
        world.admin.stubGet("/v2/alerts", 200, "{\"data\":[" + alert + "]}");
        world.admin.stubGet("/v2/alerts/" + id, 200, "{\"data\":" + alert + "}");
        world.admin.stubGet("/v2/alerts/" + id + "/logs", 200, "{\"data\":[]}");
    }

    void jira(String key, String summary, String service) {
        world.admin.stubGet("/rest/api/3/search/jql", 200, """
                {"issues":[{"key":"%s","fields":{"summary":%s,"status":{"name":"Open"},"priority":{"name":"High"},
                "updated":"%s","description":%s,"labels":["%s"]}}],"total":1}
                """.formatted(key, ScenarioWorld.jsonString(summary), Instant.now().toString(),
                ScenarioWorld.jsonString(summary), service));
        world.admin.stubGet("/rest/api/2/search", 200, "{\"issues\":[],\"total\":0}");
    }

    void slack(String channel, String text) {
        world.admin.stubGet("/api/conversations.list", 200, """
                {"ok":true,"channels":[{"id":"C123","name":"%s"}]}
                """.formatted(channel));
        world.admin.stubGet("/api/conversations.history", 200, """
                {"ok":true,"messages":[{"user":"alex","text":%s,"ts":"%d.000"}],"response_metadata":{"next_cursor":""}}
                """.formatted(ScenarioWorld.jsonString(text), Instant.now().getEpochSecond()));
    }

    void githubDeploy(String service, String description, String createdAt) {
        world.admin.stubGet("/repos/lumencart/" + service + "/deployments", 200, """
                [{"id":91,"environment":"prod","ref":"2.14.0","description":%s,"created_at":"%s",
                "creator":{"login":"alex"},"url":"https://github.example.test/deploy/91"}]
                """.formatted(ScenarioWorld.jsonString(description), createdAt));
        world.admin.stubGet("/repos/lumencart/" + service + "/releases", 200, "[]");
        world.admin.stubGet("/repos/lumencart/" + service + "/pulls", 200, "[]");
        world.admin.stubGet("/repos/lumencart/" + service + "/actions/runs", 200, "{\"workflow_runs\":[]}");
    }

    void cloudTrail(String eventName, String service, String eventTime) {
        world.admin.stubAny("POST", "/", 200, """
                {"Events":[{"EventId":"evt-1","EventName":"%s","EventTime":%s,"Username":"alex",
                "Resources":[{"ResourceName":"%s"}],
                "CloudTrailEvent":"{\\"requestParameters\\":{\\"service\\":\\"%s\\"}}"}]}
                """.formatted(eventName, eventTime, service, service));
    }

    void emptyVendors() {
        world.admin.stubGet("/incidents", 200, "{\"incidents\":[],\"more\":false}");
        world.admin.stubGet("/v2/alerts", 200, "{\"data\":[]}");
        world.admin.stubGet("/rest/api/3/search/jql", 200, "{\"issues\":[],\"total\":0}");
        world.admin.stubGet("/rest/api/2/search", 200, "{\"issues\":[],\"total\":0}");
        world.admin.stubGet("/api/conversations.list", 200, "{\"ok\":true,\"channels\":[]}");
        world.admin.stubGet("/api/0/organizations/lumencart/issues/", 200, "[]");
        world.admin.stubGet("/api/v1/monitor", 200, "[]");
        world.admin.stubGet("/api/v2/search.json", 200, "{\"results\":[]}");
        world.admin.stubGet("/api/now/table/incident", 200, "{\"result\":[]}");
        world.admin.stubGet("/wiki/rest/api/content/search", 200, "{\"results\":[]}");
    }

    Path kb(Path dir, String name, String body) throws Exception {
        Files.createDirectories(dir);
        Path file = dir.resolve(name);
        Files.writeString(file, body);
        return dir;
    }
}
