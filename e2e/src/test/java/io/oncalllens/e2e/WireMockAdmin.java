package io.oncalllens.e2e;

final class WireMockAdmin {
    private final String base;

    WireMockAdmin(String base) {
        this.base = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    void reset() {
        HttpJson.send("DELETE", base + "/__admin/mappings", MapHeaders.JSON, null);
        HttpJson.send("POST", base + "/__admin/scenarios/reset", MapHeaders.JSON, "{}");
        HttpJson.send("DELETE", base + "/__admin/requests", MapHeaders.JSON, null);
    }

    void stub(String mappingJson) {
        HttpJson.post(base + "/__admin/mappings", mappingJson);
    }

    void stubGet(String pathPattern, int status, String body) {
        stub("""
                {
                  "request": { "method": "GET", "urlPathPattern": "%s" },
                  "response": { "status": %d, "headers": { "Content-Type": "application/json" }, %s }
                }
                """.formatted(pathPattern, status, bodyField(body)));
    }

    void stubAny(String method, String pathPattern, int status, String body) {
        stub("""
                {
                  "request": { "method": "%s", "urlPathPattern": "%s" },
                  "response": { "status": %d, "headers": { "Content-Type": "application/json" }, %s }
                }
                """.formatted(method, pathPattern, status, bodyField(body)));
    }

    void stubRetryThenOk(String method, String pathPattern, String okBody) {
        stub("""
                {
                  "scenarioName": "retry",
                  "requiredScenarioState": "Started",
                  "newScenarioState": "retried",
                  "request": { "method": "%s", "urlPathPattern": "%s" },
                  "response": {
                    "status": 429,
                    "headers": { "Content-Type": "application/json", "Retry-After": "0" },
                    "body": "{\\"error\\":\\"rate limited\\"}"
                  }
                }
                """.formatted(method, pathPattern));
        stub("""
                {
                  "scenarioName": "retry",
                  "requiredScenarioState": "retried",
                  "request": { "method": "%s", "urlPathPattern": "%s" },
                  "response": { "status": 200, "headers": { "Content-Type": "application/json" }, %s }
                }
                """.formatted(method, pathPattern, bodyField(okBody)));
    }

    String requests() {
        return HttpJson.get(base + "/__admin/requests");
    }

    int count(String method, String pathPattern) {
        String json = HttpJson.post(base + "/__admin/requests/count", """
                { "method": "%s", "urlPathPattern": "%s" }
                """.formatted(method, pathPattern));
        int idx = json.indexOf("count");
        if (idx < 0) {
            return 0;
        }
        String digits = json.substring(idx).replaceAll("[^0-9]", " ").trim().split("\\s+")[0];
        return digits.isBlank() ? 0 : Integer.parseInt(digits);
    }

    static String bodyField(String body) {
        if (body == null) {
            return "\"body\": \"\"";
        }
        String trimmed = body.trim();
        if ((trimmed.startsWith("{") && trimmed.endsWith("}"))
                || (trimmed.startsWith("[") && trimmed.endsWith("]"))) {
            return "\"jsonBody\": " + trimmed;
        }
        return "\"body\": \"" + body.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static final class MapHeaders {
        static final java.util.Map<String, String> JSON = java.util.Map.of(
                "Accept", "application/json", "Content-Type", "application/json");
    }
}
