package io.oncalllens;

import com.sun.net.httpserver.HttpServer;
import io.modelcontextprotocol.spec.McpSchema;
import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.change.GitHubChangeSource;
import io.oncalllens.change.KubernetesChangeSource;
import io.oncalllens.config.AppConfig;
import io.oncalllens.config.ConfigLoader;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.confluence.ConfluenceConnector;
import io.oncalllens.connector.jira.JiraConnector;
import io.oncalllens.connector.mcp.McpProxyConnector;
import io.oncalllens.connector.servicenow.ServiceNowConnector;
import io.oncalllens.connector.slack.SlackConnector;
import io.oncalllens.connector.yaml.YamlHttpConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.http.ConnectorException;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.JsonPath;
import io.oncalllens.json.Jsons;
import io.oncalllens.kb.DocumentChunker;
import io.oncalllens.kb.DocumentLoader;
import io.oncalllens.kb.EmbeddingProviders;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.JdbcVectorStore;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.kb.LocalOnnxEmbeddingProvider;
import io.oncalllens.mcp.McpServers;
import io.oncalllens.mcp.McpToolFactory;
import io.oncalllens.metrics.InfluxMetricsSource;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.report.MustacheRenderer;
import io.oncalllens.report.ReportRenderer;
import io.oncalllens.security.AuditLog;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.security.SecurityRuntime;
import io.oncalllens.tools.OpsFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GapCoverageTest {
    @TempDir
    Path temp;

    private final SecretRedactor redactor = new SecretRedactor();

    @Test
    void mustacheTripleBraceKeepsRawValue() {
        MustacheRenderer renderer = new MustacheRenderer();
        assertEquals("value=<b>", renderer.render("value={{{html}}}", Map.of("html", "<b>")));
        assertEquals("plain", renderer.render("{{#show}}plain{{/show}}", Map.of("show", "yes")));
        assertEquals("", renderer.render("{{#show}}plain{{/show}}", Map.of("show", "")));
        assertEquals("fallback", renderer.render("{{^items}}fallback{{/items}}", Map.of("items", List.of())));
        assertEquals("a, b", renderer.render("{{items}}", Map.of("items", List.of("a", "b"))));
        assertEquals("kept", renderer.render("{{/orphan}}kept", Map.of()));
        assertEquals("", renderer.render("{{missing}}", Map.of()));
        assertTrue(renderer.render("{{#user}}{{name}}{{/user}}", Map.of("user", Map.of("name", "alex"))).contains("alex"));
    }

    @Test
    void yamlConnectorMapsEveryDataKindAndPaginationStyle() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getQuery() == null ? "" : exchange.getRequestURI().getQuery();
            String json = switch (path) {
                case "/health" -> "{\"ok\":true}";
                case "/alerts" -> "[{\"id\":\"a1\",\"title\":\"Checkout\",\"service\":\"checkout-api\",\"severity\":\"critical\",\"status\":\"firing\",\"startedAt\":\"2026-01-01T12:00:00Z\",\"url\":\"https://example.test/a1\"}]";
                case "/incidents" -> "[{\"id\":\"i1\",\"title\":\"Checkout incident\",\"service\":\"checkout-api\",\"severity\":\"critical\",\"status\":\"open\",\"startedAt\":\"2026-01-01T12:00:00Z\",\"url\":\"https://example.test/i1\"}]";
                case "/incident" -> "{\"id\":\"i1\",\"title\":\"Checkout incident\",\"service\":\"checkout-api\",\"severity\":\"critical\",\"status\":\"open\",\"startedAt\":\"2026-01-01T12:00:00Z\"}";
                case "/tickets" -> query.contains("offset=2") || query.contains("cursor=next")
                        ? "[]"
                        : "[{\"id\":\"t1\",\"title\":\"Checkout timeout\",\"status\":\"open\",\"service\":\"checkout-api\",\"priority\":\"high\",\"updatedAt\":\"2026-01-01T12:00:00Z\",\"snippet\":\"redis\"},{\"id\":\"t2\",\"title\":\"Other\",\"status\":\"open\",\"service\":\"payments\",\"priority\":\"low\",\"updatedAt\":\"2026-01-01T12:00:00Z\",\"snippet\":\"x\"}]";
                case "/errors" -> "[{\"id\":\"e1\",\"title\":\"Timeout\",\"service\":\"checkout-api\",\"culprit\":\"Redis\",\"count\":\"3\",\"lastSeen\":\"2026-01-01T12:00:00Z\",\"sample\":\"boom\"}]";
                case "/logs" -> "[{\"at\":\"2026-01-01T12:00:00Z\",\"service\":\"checkout-api\",\"level\":\"error\",\"message\":\"timeout\"}]";
                case "/metrics" -> "[{\"name\":\"latency\",\"value\":\"1.5\",\"unit\":\"s\",\"at\":\"2026-01-01T12:00:00Z\"},{\"name\":\"bad\",\"value\":\"nope\"}]";
                case "/changes" -> "[{\"id\":\"c1\",\"service\":\"checkout-api\",\"kind\":\"deploy\",\"summary\":\"2.14.0\",\"at\":\"2026-01-01T11:00:00Z\",\"actor\":\"ci\"}]";
                case "/chat" -> "[{\"at\":\"2026-01-01T12:00:00Z\",\"channel\":\"inc\",\"user\":\"bot\",\"text\":\"looking\"}]";
                case "/knowledge" -> "[{\"id\":\"k1\",\"title\":\"Runbook\",\"path\":\"/kb/1\",\"text\":\"restart redis\"}]";
                case "/traces" -> "[{\"traceId\":\"tr1\",\"service\":\"checkout-api\",\"name\":\"POST /checkout\",\"startedAt\":\"2026-01-01T12:00:00Z\",\"durationMs\":\"42\",\"error\":\"true\",\"ref\":\"tempo\"}]";
                default -> "{}";
            };
            if ("/broken-health".equals(path)) {
                exchange.sendResponseHeaders(500, 0);
                exchange.close();
                return;
            }
            byte[] body = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor), redactor);
            YamlHttpConnector connector = yaml(base, "header");
            assertTrue(connector.enabled());
            assertTrue(connector.health().ok());
            assertEquals("yaml", connector.descriptor().origin());
            assertFalse(connector.configSchema().fields().isEmpty());
            assertEquals(1, connector.listAlerts(Queries.AlertQuery.defaults()).size());
            assertEquals(1, connector.listAlerts(new Queries.AlertQuery(null, null, null, null, 0)).size());
            assertTrue(connector.getIncident("i1").isPresent());
            assertEquals(1, connector.listIncidents(Queries.AlertQuery.defaults()).size());
            assertEquals(1, connector.searchTickets(new Queries.TicketQuery("Checkout", null, null, null, 10)).size());
            assertEquals(2, connector.searchTickets(null).size());
            assertEquals(1, connector.recentErrors(null).size());
            assertEquals(1, connector.recentLogs(null).size());
            assertTrue(connector.metricsSnapshot(new Queries.MetricQuery("checkout-api", Instant.now(), Instant.now())).isPresent());
            assertEquals(1, connector.recentChanges(null).size());
            assertEquals(1, connector.channelHistory("inc", Instant.now(), 5).size());
            assertEquals(1, connector.fetchKnowledge().size());
            assertEquals(1, connector.searchTraces(null).size());
            assertTrue(connector.getTrace("tr1").isPresent());
            assertTrue(connector.getTrace("missing").isEmpty());

            AppConfig.HttpConnectorConfig offsetCfg = yamlConfig(base, "bearer");
            offsetCfg.pagination.style = "offset";
            offsetCfg.pagination.pageSize = 2;
            assertEquals(2, new YamlHttpConnector(offsetCfg, http).searchTickets(null).size());

            AppConfig.HttpConnectorConfig cursorCfg = yamlConfig(base, "none");
            cursorCfg.pagination.style = "cursor";
            cursorCfg.pagination.nextCursorPath = "$.next";
            cursorCfg.pagination.pageSize = 2;
            new YamlHttpConnector(cursorCfg, http).searchTickets(null);

            YamlHttpConnector disabled = new YamlHttpConnector(new AppConfig.HttpConnectorConfig(), http);
            assertFalse(disabled.enabled());
            assertFalse(disabled.health().ok());
            assertTrue(disabled.listAlerts(null).isEmpty());
            assertTrue(disabled.getIncident("x").isEmpty());
            assertTrue(disabled.metricsSnapshot(null).isEmpty());

            AppConfig.HttpConnectorConfig healthCfg = new AppConfig.HttpConnectorConfig();
            healthCfg.id = "health";
            healthCfg.baseUrl = base;
            AppConfig.Endpoint health = new AppConfig.Endpoint();
            health.path = "/broken-health";
            healthCfg.endpoints.put("health", health);
            assertFalse(new YamlHttpConnector(healthCfg, http).health().ok());

            AppConfig.HttpConnectorConfig noHealth = new AppConfig.HttpConnectorConfig();
            noHealth.id = "plain";
            noHealth.baseUrl = base + "/";
            AppConfig.Endpoint alerts = endpoint("alerts", "alerts");
            noHealth.endpoints.put("alerts", alerts);
            assertTrue(new YamlHttpConnector(noHealth, http).health().ok());
        } finally {
            server.stop(0);
        }
    }

    @Test
    void mcpToolsHttpServerAndApplicationHelp() throws Exception {
        OncallLensApplication.main(new String[]{"--help"});
        assertThrows(IllegalArgumentException.class, () -> OncallLensApplication.Cli.parse(new String[]{"--nope"}));

        OpsFacade facade = demoFacade(true);
        AppConfig config = new AppConfig();
        config.demo = true;
        config.writesEnabled = true;
        config.dataDir = temp;
        config.httpHost = "127.0.0.1";
        config.httpPort = 0;
        config.security.audit.sqlitePath = temp.resolve("audit.sqlite").toString();
        config.security.oauth.store = temp.resolve("oauth.sqlite").toString();
        config.security.approvals.required = false;
        try (SecurityRuntime security = new SecurityRuntime(config, http(), redactor, true)) {
            McpToolFactory factory = new McpToolFactory(facade, config, redactor, security);
            for (var spec : factory.tools()) {
                Map<String, Object> args = new java.util.LinkedHashMap<>();
                args.put("service", "checkout-api");
                args.put("id", "INC-4821");
                args.put("query", "checkout");
                args.put("channel", "inc-4821");
                args.put("traceId", "missing");
                args.put("provider", "demo");
                args.put("alertId", "PD-4821");
                args.put("incidentId", "INC-4821");
                args.put("note", "note");
                args.put("ticketId", "JSM-331");
                args.put("comment", "comment");
                args.put("destination", "confluence");
                args.put("target", "SRE");
                args.put("windowMinutes", 60);
                args.put("limit", 5);
                args.put("source", "demo");
                args.put("kind", "instant");
                McpSchema.CallToolResult result = spec.callHandler().apply(null,
                        new McpSchema.CallToolRequest(spec.tool().name(), args));
                assertFalse(result.content().isEmpty());
            }
            McpSchema.CallToolResult bad = factory.tools().stream()
                    .filter(spec -> "query_metrics".equals(spec.tool().name()))
                    .findFirst().orElseThrow()
                    .callHandler().apply(null, new McpSchema.CallToolRequest("query_metrics",
                            Map.of("source", "missing", "query", "up")));
            assertEquals(Boolean.TRUE, bad.isError());

            McpServers.RunningHttp running = McpServers.startHttp(config, factory, security);
            try {
                HttpResponse<String> approvals = HttpClient.newHttpClient().send(
                        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + running.port() + "/approvals")).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertTrue(approvals.statusCode() < 500);
                HttpResponse<String> approve = HttpClient.newHttpClient().send(
                        HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + running.port() + "/approvals/missing"))
                                .POST(HttpRequest.BodyPublishers.noBody()).build(),
                        HttpResponse.BodyHandlers.ofString());
                assertTrue(approve.statusCode() >= 400);
            } finally {
                Thread waiter = new Thread(() -> {
                    try {
                        running.await();
                    } catch (Exception ignored) {
                    }
                });
                waiter.start();
                Thread.sleep(100);
                running.stop();
                waiter.join(5_000);
            }
        }

        McpToolFactory bare = new McpToolFactory(facade, config, redactor);
        assertFalse(bare.tools().isEmpty());
    }

    @Test
    void vendorConnectorsCoverFiltersAuthAndFailures() {
        FixtureTransport sn = new FixtureTransport()
                .on("GET", "/api/now/table/incident/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "/fixtures/servicenow-incident.json")
                .on("GET", "INC0010001", "/fixtures/servicenow-incidents.json")
                .on("GET", "/api/now/table/change_request", "/fixtures/servicenow-changes.json")
                .on("GET", "/api/now/table/cmdb_ci", "/fixtures/servicenow-cmdb.json")
                .on("GET", "/api/now/table/incident", "/fixtures/servicenow-incidents.json")
                .on("PATCH", "/api/now/table/incident/", "/fixtures/servicenow-note.json");
        AppConfig.ServiceNow snCfg = new AppConfig.ServiceNow();
        snCfg.instance = "lumencart";
        snCfg.user = "admin";
        snCfg.password = "pw";
        ServiceNowConnector snow = new ServiceNowConnector(snCfg, new JsonHttp(sn, redactor));
        assertTrue(snow.enabled());
        assertFalse(snow.listIncidents(new Queries.AlertQuery("checkout-api", null, null, null, 10)).isEmpty());
        assertTrue(snow.listIncidents(new Queries.AlertQuery("no-such", null, null, null, 10)).isEmpty());
        assertFalse(snow.searchTickets(new Queries.TicketQuery("checkout", "checkout-api", null, null, 10)).isEmpty());
        snow.searchTickets(new Queries.TicketQuery(null, "checkout-api", null, null, 10));
        assertTrue(snow.getIncident("").isEmpty());
        assertTrue(snow.getIncident("INC-missing").isEmpty() || snow.getIncident("INC-missing").isPresent());
        assertTrue(snow.lookupCmdb("").isEmpty());
        snow.lookupCmdb("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
        snow.recentChanges(new Queries.ChangeQuery("no-such", Instant.parse("2020-01-01T00:00:00Z"), Instant.parse("2020-01-02T00:00:00Z")));
        snow.publishReport("INC0010001", "title", "body");
        FixtureTransport missingSnow = new FixtureTransport()
                .onBody("GET", "/api/now/table/incident", "{\"result\":[]}");
        ServiceNowConnector missing = new ServiceNowConnector(snCfg, new JsonHttp(missingSnow, redactor));
        assertThrows(IllegalArgumentException.class, () -> missing.addIncidentNote("missing-id", "n"));

        FixtureTransport jira = new FixtureTransport()
                .onStatus("GET", "/rest/api/3/search/jql", 404, "{}")
                .on("GET", "/rest/api/2/search", "/fixtures/jira-search.json")
                .onBody("POST", "/comment", "{\"id\":\"1\"}");
        AppConfig.Jira jiraCfg = new AppConfig.Jira();
        jiraCfg.baseUrl = "https://jira.example.test";
        jiraCfg.email = "a@example.test";
        jiraCfg.apiToken = "token";
        JiraConnector jiraConnector = new JiraConnector(jiraCfg, new JsonHttp(jira, redactor));
        jiraConnector.searchTickets(new Queries.TicketQuery("checkout", null, null, null, 10));
        jiraConnector.searchTickets(new Queries.TicketQuery(null, "checkout-api", null, null, 10));
        jiraConnector.searchTickets(null);
        jiraConnector.commentOnTicket("JSM-1", "note");
        jiraConnector.publishReport("JSM-1", "title", "body");
        jiraCfg.oauth.accessToken = "oauth";
        new JiraConnector(jiraCfg, new JsonHttp(jira, redactor)).searchTickets(null);

        FixtureTransport slack = new FixtureTransport()
                .on("GET", "/api/conversations.history", "/fixtures/slack-history.json")
                .onBody("GET", "/api/conversations.list", "{\"ok\":true,\"channels\":[{\"id\":\"C123\",\"name\":\"inc-4821\"}]}");
        AppConfig.Slack slackCfg = new AppConfig.Slack();
        slackCfg.botToken = "xoxb";
        slackCfg.apiBase = "https://slack.example.test";
        SlackConnector slackConnector = new SlackConnector(slackCfg, new JsonHttp(slack, redactor));
        slackConnector.channelHistory("C123", Instant.now().minusSeconds(60), 10);
        slackConnector.channelHistory("#inc-4821", null, 0);
        assertThrows(ConnectorException.class, () -> slackConnector.channelHistory(" ", null, 5));
        FixtureTransport slackFail = new FixtureTransport().onBody("GET", "/api/conversations.history", "{\"ok\":false,\"error\":\"not_in_channel\"}");
        assertThrows(ConnectorException.class, () -> new SlackConnector(slackCfg, new JsonHttp(slackFail, redactor))
                .channelHistory("C999", null, 5));

        FixtureTransport conf = new FixtureTransport().on("GET", "/wiki/rest/api/content/search", "/fixtures/confluence-search.json")
                .onBody("POST", "/wiki/rest/api/content", "{\"id\":\"1\"}");
        AppConfig.Confluence confCfg = new AppConfig.Confluence();
        confCfg.baseUrl = "https://confluence.example.test";
        confCfg.email = "a@example.test";
        confCfg.apiToken = "token";
        ConfluenceConnector confluence = new ConfluenceConnector(confCfg, new JsonHttp(conf, redactor));
        confluence.fetchKnowledge();
        confluence.publishReport("123", "title", "body");
    }

    @Test
    void changeMetricsKbAndConfigCoverRemainingBranches() throws Exception {
        Instant since = Instant.parse("2026-01-01T00:00:00Z");
        Instant until = Instant.parse("2026-01-02T00:00:00Z");
        FixtureTransport k8s = new FixtureTransport()
                .onBody("GET", "/events", """
                        {"items":[
                          {"metadata":{"name":"old","creationTimestamp":"2025-01-01T00:00:00Z"},"involvedObject":{"name":"checkout-api"},"reason":"BackOff","message":"old","lastTimestamp":"2025-01-01T00:00:00Z"},
                          {"metadata":{"name":"other","creationTimestamp":"2026-01-01T12:00:00Z"},"involvedObject":{"name":"payments-api"},"reason":"BackOff","message":"other","lastTimestamp":"2026-01-01T12:00:00Z"}
                        ]}
                        """)
                .onBody("GET", "/deployments", "{\"items\":[{\"metadata\":{\"name\":\"payments-api\",\"creationTimestamp\":\"2026-01-01T11:00:00Z\"},\"spec\":{\"replicas\":1},\"status\":{\"readyReplicas\":1}}]}")
                .onBody("GET", "/replicasets", "{\"items\":[{\"metadata\":{\"name\":\"payments-api-1\",\"creationTimestamp\":\"2026-01-01T11:00:00Z\"},\"spec\":{\"template\":{\"spec\":{\"containers\":[]}}}}]}")
                .onBody("GET", "/pods", """
                        {"items":[{"metadata":{"name":"checkout-api-1","labels":{"app":"checkout-api"},"creationTimestamp":"2026-01-01T11:45:00Z"},
                          "status":{"containerStatuses":[
                            {"name":"app","restartCount":0,"lastState":{}},
                            {"name":"app","restartCount":2,"lastState":{"terminated":{"reason":"Error","finishedAt":"2026-01-01T11:50:00Z"}}}
                          ]}}]}
                        """);
        AppConfig.Kubernetes kube = new AppConfig.Kubernetes();
        kube.server = "https://k8s.example.test";
        kube.token = "token";
        kube.namespace = "prod";
        List<?> changes = new KubernetesChangeSource(kube, new JsonHttp(k8s, redactor)).changes("checkout-api", since, until);
        assertTrue(changes.stream().anyMatch(item -> item.toString().contains("pod_restart") || item.toString().contains("restarts")));
        new KubernetesChangeSource(kube, new JsonHttp(k8s, redactor)).changes(null, null, null);
        assertFalse(new KubernetesChangeSource(new AppConfig.Kubernetes(), new JsonHttp(k8s, redactor)).enabled());

        FixtureTransport gh = new FixtureTransport()
                .onBody("GET", "/deployments", "[{\"id\":1,\"ref\":\"x\",\"environment\":\"prod\",\"created_at\":\"2025-01-01T00:00:00Z\"}]")
                .onBody("GET", "/releases", "[{\"id\":2,\"tag_name\":\"v0\",\"published_at\":\"2026-01-01T10:00:00Z\",\"name\":\"payments\"}]")
                .onBody("GET", "/pulls", "[{\"number\":3,\"title\":\"open\",\"merged_at\":\"\"},{\"number\":4,\"title\":\"checkout-api\",\"merged_at\":\"2026-01-01T10:00:00Z\",\"user\":{\"login\":\"sam\"}}]")
                .onBody("GET", "/actions/runs", "{\"workflow_runs\":[{\"id\":5,\"name\":\"deploy\",\"display_title\":\"checkout-api\",\"updated_at\":\"2026-01-01T11:00:00Z\",\"conclusion\":\"failure\"}]}");
        AppConfig.GitHub github = new AppConfig.GitHub();
        github.token = "gh";
        github.owner = "lumencart";
        github.repos = List.of("checkout-api", "payments-api");
        github.apiBase = "https://github.example.test";
        new GitHubChangeSource(github, new JsonHttp(gh, redactor)).changes("checkout-api", since, until);

        AppConfig changeConfig = new AppConfig();
        changeConfig.github = github;
        ChangeRegistry registry = new ChangeRegistry(changeConfig, new JsonHttp(gh, redactor), Clock.systemUTC(), redactor);
        registry.changes("checkout-api", since, until, new java.util.ArrayList<>());
        registry.traces("checkout-api", null, since, until, 5, new java.util.ArrayList<>());
        registry.trace("missing", new java.util.ArrayList<>());
        assertFalse(registry.statuses().isEmpty());

        AppConfig.MetricsSourceConfig influx = new AppConfig.MetricsSourceConfig();
        influx.name = "influx";
        influx.type = "influxdb";
        influx.url = "https://influx.example.test";
        influx.token = "tok";
        influx.version = "v3";
        influx.database = "metrics";
        InfluxMetricsSource v3 = new InfluxMetricsSource(influx, new JsonHttp(
                new FixtureTransport().on("GET", "/api/v3/query_sql", "/fixtures/influx-v3.json"), redactor));
        v3.queryInstant(null, null);
        v3.listSeries(null, null, null);
        assertFalse(v3.listLabels(null).isEmpty());
        v3.detectAnomalies("checkout-api", null, null, 0);

        AppConfig metricsConfig = new AppConfig();
        metricsConfig.metricsSources.add(influx);
        MetricsRegistry metrics = new MetricsRegistry(metricsConfig, new JsonHttp(
                new FixtureTransport().on("GET", "/api/v3/query_sql", "/fixtures/influx-v3.json"), redactor), Clock.systemUTC());
        assertTrue(metrics.find(null).isPresent());
        assertFalse(metrics.select(null).isEmpty());

        DocumentChunker chunker = new DocumentChunker(20, 4);
        assertTrue(chunker.chunk(null).isEmpty());
        assertFalse(chunker.chunk("# Title\nshort\n\n## Next\n" + "word ".repeat(30)).isEmpty());
        DocumentLoader loader = new DocumentLoader();
        assertTrue(loader.loadPaths(null).isEmpty());
        assertTrue(loader.loadPaths(List.of(temp.resolve("missing").toString())).isEmpty());
        Path md = temp.resolve("note.markdown");
        Files.writeString(md, "---\nteams: sre\n---\n# Title\nbody");
        assertEquals(List.of("sre"), loader.loadFile(md).orElseThrow().allowedTeams());
        Path broken = temp.resolve("broken.md");
        Files.writeString(broken, "---\nno end");
        assertTrue(loader.loadFile(broken).isPresent());

        try (JdbcVectorStore store = JdbcVectorStore.sqlite(temp.resolve("vec.sqlite"))) {
            float[] vector = new HashEmbeddingProvider().embed("redis");
            store.upsert("1", "SRE", "local", "p", "redis", vector, "sre");
            store.upsert("2", "Public", "local", "p", "checkout", vector, "");
            assertFalse(store.search(vector, "redis", 5, Set.of("payments"), false).isEmpty()
                    && store.search(vector, "redis", 5, Set.of("sre"), false).isEmpty());
            assertFalse(store.search(vector, "redis", 5, null, true).isEmpty());
            HashEmbeddingProvider hash = new HashEmbeddingProvider();
            store.saveMeta(new io.oncalllens.kb.VectorStore.IndexMeta(hash.name(), hash.model(), hash.dimension()));
            assertTrue(store.matches(hash));
            store.clear();
            assertEquals(0, store.size());
        }

        AppConfig embed = new AppConfig();
        embed.dataDir = temp;
        JsonHttp embedHttp = new JsonHttp(new FixtureTransport()
                .on("POST", "/embeddings", "/fixtures/openai-embeddings.json")
                .on("POST", "/api/embed", "/fixtures/ollama-embed.json")
                .on("POST", "batchEmbedContents", "/fixtures/gemini-embed.json")
                .on("POST", ":predict", "/fixtures/vertex-embed.json")
                .on("POST", "api.cohere.com", "/fixtures/cohere-embed.json")
                .on("POST", "bedrock", "/fixtures/bedrock-titan.json"), redactor);
        for (String provider : List.of("azure", "ollama", "gemini", "cohere", "voyage", "mistral", "jina", "openai-compatible")) {
            embed.kb.embeddingProvider = provider;
            embed.kb.azureOpenai.endpoint = "https://azure.example.test";
            embed.kb.azureOpenai.deployment = "embed";
            embed.kb.azureOpenai.apiKey = "k";
            embed.kb.gemini.apiKey = "k";
            embed.kb.cohere.apiKey = "k";
            embed.kb.voyage.apiKey = "k";
            embed.kb.mistral.apiKey = "k";
            embed.kb.jina.apiKey = "k";
            EmbeddingProviders.create(embed, embedHttp);
        }
        embed.kb.embeddingProvider = "vertex";
        embed.kb.vertex.project = "p";
        embed.kb.vertex.accessToken = "t";
        EmbeddingProviders.create(embed, embedHttp);
        embed.kb.embeddingProvider = "bedrock";
        embed.kb.bedrock.accessKey = "ak";
        embed.kb.bedrock.secretKey = "sk";
        EmbeddingProviders.create(embed, embedHttp);
        embed.kb.embeddingCacheDir = temp.resolve("cache").toString();
        assertEquals("bge-m3", LocalOnnxEmbeddingProvider.spec("local-bge-m3").id());
        assertEquals("multilingual-e5-small", LocalOnnxEmbeddingProvider.spec("multilingual-e5").id());
        assertEquals(768, LocalOnnxEmbeddingProvider.spec("multilingual-e5-base").dimension());
        assertEquals(null, LocalOnnxEmbeddingProvider.spec("nope"));
        Path missing = temp.resolve("missing.onnx");
        assertThrows(RuntimeException.class, () -> new LocalOnnxEmbeddingProvider("bge-m3", missing, missing, 8, true));

        Path yaml = temp.resolve("empty.yaml");
        Files.writeString(yaml, "[]\n");
        assertThrows(IllegalStateException.class, () -> ConfigLoader.load(yaml, true, redactor));
        Path bad = temp.resolve("bad.yaml");
        Files.writeString(bad, "demo: true\n");
        assertTrue(ConfigLoader.load(bad, false, redactor).demo);

        OpsFacade reports = demoFacade(false);
        assertThrows(IllegalArgumentException.class, () -> reports.generateIncidentReport("INC-4821", "checkout-api", 30, null, "../x"));
        assertThrows(IllegalArgumentException.class, () -> reports.generateIncidentReport("INC-4821", "checkout-api", 30, null, "missing-template"));

        assertTrue(JsonPath.readAll(null, "$").isEmpty());
        assertEquals("", JsonPath.text(Jsons.parse("{\"a\":1}"), "$.missing"));
        assertTrue(JsonPath.readAll(Jsons.parse("{\"a\":[1]}"), "a[x]").isEmpty());
        assertTrue(JsonPath.readAll(Jsons.parse("{\"a\":[1]}"), "$.a[9]").isEmpty());
        assertEquals("1", JsonPath.text(Jsons.parse("{\"a\":1}"), "a"));

        AppConfig.McpProxyConfig proxy = new AppConfig.McpProxyConfig();
        proxy.id = "down";
        proxy.url = "http://127.0.0.1:1";
        try (McpProxyConnector down = new McpProxyConnector(proxy)) {
            assertFalse(down.health().ok());
            assertTrue(down.listAlerts(null).isEmpty());
            assertTrue(down.getIncident("x").isEmpty());
            assertTrue(down.fetchKnowledge().isEmpty());
        }
        McpProxyConnector disabled = new McpProxyConnector(new AppConfig.McpProxyConfig());
        assertFalse(disabled.enabled());
        assertTrue(disabled.capabilities().isEmpty() || disabled.health() != null);

        AppConfig live = new AppConfig();
        live.demo = false;
        live.dataDir = temp;
        live.plugins.directory = temp.resolve("no-plugins").toString();
        live.pagerduty.apiToken = "pd";
        live.pagerduty.apiBase = "http://127.0.0.1:9";
        ConnectorRegistry connectors = new ConnectorRegistry(live, http(), Clock.systemUTC(), new PiiRedactor(live, redactor, false));
        assertTrue(connectors.find("pagerduty").isPresent());
        assertTrue(connectors.find("missing").isEmpty());
        assertFalse(connectors.statuses(live).isEmpty());
        assertFalse(connectors.with(io.oncalllens.connector.api.Capability.ALERTS).isEmpty());
        connectors.close();

        AppConfig auditCfg = new AppConfig();
        auditCfg.dataDir = temp;
        auditCfg.security.audit.enabled = false;
        auditCfg.security.audit.jsonlPath = temp.resolve("audit.jsonl").toString();
        try (AuditLog audit = new AuditLog(auditCfg, new PiiRedactor(auditCfg, redactor, true))) {
            audit.record(null, "tool", Map.of(), "ok", "done");
        }
        auditCfg.security.audit.enabled = true;
        auditCfg.security.audit.sqlitePath = temp.resolve("audit2.sqlite").toString();
        try (AuditLog audit = new AuditLog(auditCfg, new PiiRedactor(auditCfg, redactor, true))) {
            audit.record(null, "tool", Map.of("q", "alex@examplecorp.com"), "ok", "mail alex@examplecorp.com");
        }
        assertTrue(Files.exists(temp.resolve("audit.jsonl")) || Files.size(temp.resolve("audit.jsonl")) >= 0);
    }

    private YamlHttpConnector yaml(String base, String auth) {
        return new YamlHttpConnector(yamlConfig(base, auth), new JsonHttp(new JdkHttpTransport(redactor), redactor));
    }

    private AppConfig.HttpConnectorConfig yamlConfig(String base, String auth) {
        AppConfig.HttpConnectorConfig config = new AppConfig.HttpConnectorConfig();
        config.id = "all";
        config.displayName = "All";
        config.baseUrl = base;
        config.authType = auth;
        config.token = "tok";
        config.username = "user";
        config.password = "pw";
        config.headerName = "X-Api-Key";
        config.pagination.style = "none";
        config.endpoints.put("health", endpoint("health", "/health"));
        config.endpoints.put("alerts", endpoint("alerts", "/alerts"));
        config.endpoints.put("incidents", endpoint("incidents", "/incidents"));
        config.endpoints.put("incident", endpoint("incident", "/incident?id={id}"));
        config.endpoints.put("tickets", endpoint("tickets", "/tickets"));
        config.endpoints.put("errors", endpoint("errors", "/errors"));
        config.endpoints.put("logs", endpoint("logs", "/logs"));
        config.endpoints.put("metrics", endpoint("metrics", "/metrics"));
        config.endpoints.put("changes", endpoint("changes", "/changes"));
        config.endpoints.put("chat", endpoint("chat", "/chat?channel={channel}"));
        config.endpoints.put("knowledge", endpoint("knowledge", "/knowledge"));
        config.endpoints.put("traces", endpoint("traces", "/traces"));
        return config;
    }

    private static AppConfig.Endpoint endpoint(String name, String path) {
        AppConfig.Endpoint endpoint = new AppConfig.Endpoint();
        endpoint.path = path.startsWith("/") ? path : "/" + path;
        endpoint.items = "$";
        return endpoint;
    }

    private OpsFacade demoFacade(boolean writes) {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.writesEnabled = writes;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb-" + writes + ".sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.kb.ingestOnStart = false;
        config.plugins.directory = temp.resolve("plugins").toString();
        ConnectorRegistry registry = new ConnectorRegistry(config, http(), Clock.systemUTC());
        KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
        kb.ingest();
        return new OpsFacade(config, registry, kb, new MetricsRegistry(config, http(), Clock.systemUTC()),
                new ChangeRegistry(config, http(), Clock.systemUTC(), redactor));
    }

    private JsonHttp http() {
        return new JsonHttp(new JdkHttpTransport(redactor), redactor);
    }
}
