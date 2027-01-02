package io.oncalllens.config;

import com.sun.net.httpserver.HttpServer;
import io.oncalllens.Version;
import io.oncalllens.http.ConnectorException;
import io.oncalllens.json.Jsons;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigCheckTest {
    private final Map<String, Integer> statuses = new ConcurrentHashMap<>();
    private final Map<String, String> bodies = new ConcurrentHashMap<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private String base;

    @TempDir
    Path temp;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            requests.add(exchange.getRequestMethod() + " " + path);
            byte[] body = bodies.getOrDefault(path, "{\"ok\":true}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(statuses.getOrDefault(path, 200), body.length);
            try (var out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void everyBuiltInSourceIsTestedWithoutWriting() throws Exception {
        Result result = check("""
                pagerduty: {apiToken: pd-token, apiBase: BASE/pd}
                opsgenie: {apiKey: og-key, apiBase: BASE/og}
                sentry: {authToken: sentry-token, organization: acme, apiBase: BASE/sentry}
                grafana: {url: BASE/grafana, token: gf-token, prometheusDatasourceUid: prom, lokiDatasourceUid: loki}
                datadog: {apiKey: dd-key, appKey: dd-app, apiBase: BASE/dd}
                jira: {baseUrl: BASE/jira, email: a@example.com, apiToken: jira-token}
                zendesk: {apiBase: BASE/zd, email: a@example.com, apiToken: zd-token}
                slack: {botToken: slack-token, apiBase: BASE/slack}
                confluence: {baseUrl: BASE/conf, email: a@example.com, apiToken: conf-token}
                servicenow: {url: BASE/sn, token: sn-token}
                github: {token: gh-token, owner: acme, repo: shop, apiBase: BASE/gh}
                argocd: {url: BASE/argo, token: argo-token}
                cloudtrail: {accessKey: ak, secretKey: sk, endpoint: BASE/ct}
                azureActivity: {subscriptionId: sub, accessToken: az-token, endpoint: BASE/az}
                tempo: {url: BASE/tempo}
                jaeger: {url: BASE/jaeger}
                metrics:
                  sources:
                    - {name: prom, type: prometheus, url: BASE/prom}
                    - {name: flux, type: influxdb, url: BASE/flux, token: influx-token, org: o, bucket: b}
                    - {name: search, type: elasticsearch, url: BASE/es}
                    - {name: unused, type: mimir, url: ""}
                """);
        assertEquals(0, result.code(), result.out());
        assertTrue(result.out().contains("20 ok, 0 failed, 0 not tested"), result.out());
        // CloudTrail and Influx only offer queries over POST.
        assertEquals(List.of("POST /ct", "POST /flux/api/v2/query"),
                requests.stream().filter(request -> !request.startsWith("GET")).sorted().toList());
    }

    @Test
    void failuresSayWhatToFixAndHideSecrets() throws Exception {
        statuses.put("/jira/rest/api/2/myself", 401);
        bodies.put("/jira/rest/api/2/myself", "{\"error\":\"bad token jira-secret-value\"}");
        bodies.put("/slack/api/auth.test", "{\"ok\":false,\"error\":\"invalid_auth\"}");
        statuses.put("/grafana/api/datasources/proxy/uid/typo/api/v1/query", 404);
        bodies.put("/prom/api/v1/query", "<html>sign in</html>");
        Result result = check("""
                jira: {baseUrl: BASE/jira, email: a@example.com, apiToken: jira-secret-value}
                slack: {botToken: slack-token, apiBase: BASE/slack}
                grafana: {url: BASE/grafana, token: gf-token, prometheusDatasourceUid: typo}
                opsgenie: {apiKey: og-key, apiBase: "http://127.0.0.1:1"}
                metrics:
                  sources:
                    - {name: prom, type: prometheus, url: BASE/prom}
                """);
        assertEquals(1, result.code());
        assertLine(result, "FAIL", "jira", "credentials were rejected");
        assertLine(result, "FAIL", "slack", "invalid_auth");
        assertLine(result, "FAIL", "grafana", "prometheusDatasourceUid");
        assertLine(result, "FAIL", "opsgenie", "could not connect");
        assertLine(result, "FAIL", "metrics/prom", "other than JSON");
        assertLine(result, "OK", "kubernetes", "connected");
        assertFalse(result.out().contains("jira-secret-value"), result.out());
    }

    @Test
    void settingsTheServerWouldIgnoreAreReported() throws Exception {
        Result result = check("""
                connectors: [pagerduty]
                sentry: {authToken: sentry-token}
                github: {token: gh-token, repos: [acme/shop]}
                argocd: {url: BASE/argo}
                jira: {email: a@example.com, apiToken: jira-token}
                metrics:
                  sources:
                    - {name: typo, type: promethius, url: BASE/prom}
                    - {name: flux, type: influxdb, url: BASE/flux}
                """);
        assertEquals(1, result.code());
        assertLine(result, "FAIL", "pagerduty", "no credentials");
        assertLine(result, "FAIL", "sentry", "missing organization");
        assertLine(result, "FAIL", "github", "missing owner");
        assertLine(result, "FAIL", "argocd", "missing token");
        assertLine(result, "FAIL", "jira", "missing baseUrl");
        assertLine(result, "FAIL", "metrics/typo", "unknown type: promethius");
        assertLine(result, "FAIL", "metrics/flux", "token");
    }

    @Test
    void yamlConnectorsAreTestedOnlyWithAHealthEndpoint() throws Exception {
        statuses.put("/down/health", 500);
        Result result = check("""
                httpConnectors:
                  - {id: plain, baseUrl: BASE/plain}
                  - {id: up, baseUrl: BASE/up, endpoints: {health: {path: /health}}}
                  - {id: down, baseUrl: BASE/down, endpoints: {health: {path: /health}}}
                """);
        assertLine(result, "SKIP", "plain", "no connection test");
        assertLine(result, "OK", "up", "connected");
        assertLine(result, "FAIL", "down", "HTTP 500");
    }

    @Test
    void missingFileAndInvalidSettingsFail() throws Exception {
        Result missing = run(temp.resolve("nope.yaml"), false);
        assertEquals(1, missing.code());
        assertTrue(missing.out().contains("config file not found"), missing.out());
        Result invalid = check("grafana: {url: BASE/grafana}\n");
        assertEquals(1, invalid.code());
        assertTrue(invalid.out().contains("grafana is missing token"), invalid.out());
    }

    @Test
    void oauthTokensAreRefreshedBeforeTheTest() throws Exception {
        String oauth = "oauth: {clientId: id, clientSecret: secret-value, refreshToken: refresh-value, tokenUrl: BASE/token}";
        bodies.put("/token", "{\"access_token\":\"fresh-value\",\"expires_in\":3600}");
        String yaml = "confluence: {baseUrl: BASE/conf, spaceKey: OPS, " + oauth + "}\n";
        Result refreshed = check(yaml);
        assertEquals(0, refreshed.code(), refreshed.out());
        assertTrue(requests.contains("POST /token"), requests.toString());

        statuses.put("/token", 403);
        Files.delete(temp.resolve("oauth.sqlite"));
        Result rejected = check(yaml);
        assertEquals(1, rejected.code());
        assertLine(rejected, "FAIL", "oauth", "lack permission");

        Result partial = check("slack: {oauth: {clientId: id}}\n");
        assertLine(partial, "FAIL", "slack", "missing oauth.clientSecret, oauth.refreshToken");
    }

    @Test
    void unusableKubeconfigIsReported() throws Exception {
        Path config = temp.resolve("kubeconfig");
        String section = "kubernetes: {kubeconfig: '" + config + "'}\n";
        assertLine(check("", section), "FAIL", "kubernetes", "Failed to read kubeconfig");
        Files.writeString(config, """
                current-context: dev
                contexts: [{name: dev, context: {cluster: dev, user: dev}}]
                clusters: [{name: dev, cluster: {server: 'https://127.0.0.1:1'}}]
                users: [{name: dev, user: {client-certificate-data: abc}}]
                """);
        assertLine(check("", section), "FAIL", "kubernetes", "current user has a token");
    }

    @Test
    void networkAndHttpErrorsGetAPlainExplanation() {
        assertTrue(describe(new java.net.ConnectException()).startsWith("could not connect"));
        assertTrue(describe(new java.net.UnknownHostException("x")).startsWith("the host name does not resolve"));
        assertTrue(describe(new java.net.http.HttpTimeoutException("x")).startsWith("the server did not answer"));
        assertTrue(describe(new javax.net.ssl.SSLHandshakeException("x")).startsWith("the TLS certificate"));
        assertTrue(ConfigCheck.describe(new ConnectorException("x", 404)).startsWith("not found"));
        assertTrue(ConfigCheck.describe(new ConnectorException("x", 429)).startsWith("rate limited"));
        assertEquals("x", ConfigCheck.describe(new ConnectorException("x", 500)));
    }

    private static String describe(Exception cause) {
        return ConfigCheck.describe(new ConnectorException("HTTP request failed", cause));
    }

    @Test
    void demoModeNeedsNoConnection() throws Exception {
        Path file = Files.writeString(temp.resolve("empty.yaml"), "");
        assertEquals(0, run(file, true).code());
        assertTrue(requests.isEmpty());
    }

    @Test
    void registryManifestMatchesTheRelease() throws Exception {
        JsonNode manifest = Jsons.parse(Files.readString(Path.of("server.json")));
        JsonNode image = manifest.path("packages").get(0);
        assertEquals(Version.VALUE, manifest.path("version").asString(""));
        assertTrue(image.path("identifier").asString("").endsWith(":" + Version.VALUE));
        assertFalse(image.has("version"), "the MCP Registry rejects a version field on container packages");
        assertTrue(Files.readString(Path.of("Dockerfile")).contains(
                "LABEL io.modelcontextprotocol.server.name=\"" + manifest.path("name").asString("") + "\""));
        assertTrue(Files.readString(Path.of("docker-compose.yml")).contains("image: oncall-lens:" + Version.VALUE + "\n"));
    }

    private Result check(String yaml) throws Exception {
        // An explicit cluster keeps the test away from the developer's own kubeconfig.
        return check(yaml, "kubernetes: {server: BASE/k8s, token: k8s-token}\n");
    }

    private Result check(String yaml, String kubernetes) throws Exception {
        String text = yaml + "\ndataDir: '" + temp + "'\nplugins: {directory: '" + temp.resolve("plugins") + "'}\n"
                + kubernetes;
        return run(Files.writeString(temp.resolve("config.yaml"), text.replace("BASE", base)), false);
    }

    private static Result run(Path file, boolean demo) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int code = ConfigCheck.run(file, demo, new SecretRedactor(), new PrintStream(bytes, true, StandardCharsets.UTF_8));
        return new Result(code, bytes.toString(StandardCharsets.UTF_8));
    }

    private static void assertLine(Result result, String status, String name, String detail) {
        assertTrue(result.out().lines().anyMatch(line -> line.startsWith(status) && line.contains(" " + name + " ")
                && line.contains(detail)), status + " " + name + " " + detail + "\n" + result.out());
    }

    private record Result(int code, String out) {}
}
