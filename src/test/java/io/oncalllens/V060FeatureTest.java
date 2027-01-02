package io.oncalllens;

import io.oncalllens.benchmark.BenchmarkRunner;
import io.oncalllens.bot.IncidentBot;
import io.oncalllens.config.AppConfig;
import io.oncalllens.config.ConfigLoader;
import io.oncalllens.console.ConsoleService;
import io.oncalllens.console.ReviewStore;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.mcp.McpServers;
import io.oncalllens.mcp.McpToolFactory;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.postmortem.PostmortemService;
import io.oncalllens.security.AuditLog;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.Principal;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.security.SecurityRuntime;
import io.oncalllens.tools.OpsFacade;
import io.oncalllens.webhook.WebhookInbox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class V060FeatureTest {
    @TempDir
    Path temp;

    @Test
    void yamlLoadsConsoleBotAndPostmortemSettings() throws Exception {
        Path yaml = temp.resolve("v060.yaml");
        Files.writeString(yaml, """
                demo: true
                dataDir: %s
                console:
                  enabled: true
                  store: reviews.sqlite
                bot:
                  enabled: true
                  createChannels: false
                  postUpdates: true
                  slackApiBase: http://127.0.0.1:9
                  teamsApiBase: http://127.0.0.1:9
                  teamsTeamId: lumen-ops
                postmortem:
                  templatesDir: %s
                  defaultTemplate: postmortem.md
                """.formatted(temp.toAbsolutePath(), temp.toAbsolutePath()));
        AppConfig config = ConfigLoader.load(yaml, false, new SecretRedactor());
        assertTrue(config.console.enabled);
        assertTrue(config.bot.enabled);
        assertFalse(config.bot.createChannels);
        assertEquals("http://127.0.0.1:9", config.bot.slackApiBase);
        assertEquals("postmortem.md", config.postmortem.defaultTemplate);
    }

    @Test
    void postmortemMarksUnknownsRedactsPiiAndLoadsCustomTemplates() throws Exception {
        try (Harness harness = harness(true)) {
            harness.config.security.pii.enabled = true;
            Path templates = temp.resolve("templates");
            Files.createDirectories(templates);
            Files.writeString(templates.resolve("brief.md"), "CUSTOM {{incidentId}} {{cause}} {{#unknowns}}{{.}} {{/unknowns}}");
            harness.config.postmortem.templatesDir = templates.toString();
            PostmortemService service = new PostmortemService(harness.config, harness.facade);
            Map<String, Object> generated = service.generate("INC-4821", "checkout-api", 90, null);
            String body = String.valueOf(generated.get("body"));
            assertTrue(body.toLowerCase().contains("blameless"), body);
            assertTrue(body.contains("Timeline") || body.contains("timeline"), body);
            assertFalse(body.contains("alex@examplecorp.com"), body);
            Map<String, Object> custom = service.generate("INC-4821", "checkout-api", 90, "brief.md");
            assertTrue(String.valueOf(custom.get("body")).startsWith("CUSTOM"), String.valueOf(custom.get("body")));
            assertThrows(IllegalArgumentException.class,
                    () -> service.generate("INC-4821", "checkout-api", 90, "../secret.md"));
            Map<String, Object> empty = service.generate("INC-NONE", "no-such-service", 5, null);
            assertTrue(String.valueOf(empty.get("body")).toLowerCase().contains("unknown")
                    || !((List<?>) empty.get("unknowns")).isEmpty(), String.valueOf(empty));
        }
    }

    @Test
    void consoleReviewsApprovesAndIndexesWithTeamAcl() throws Exception {
        try (Harness harness = harness(true)) {
            harness.config.webhooks.serviceTeams.put("checkout-api", "sre");
            ReviewStore store = new ReviewStore(harness.config);
            PostmortemService postmortems = new PostmortemService(harness.config, harness.facade);
            ConsoleService console = new ConsoleService(harness.config, harness.inbox, store, harness.facade,
                    postmortems, harness.kb, harness.audit);
            Principal sre = new Principal("sre", "alex", List.of("sre"), Set.of("sre"), false, false);
            Principal payments = new Principal("pay", "pat", List.of("payments"), Set.of("payments"), false, false);
            assertFalse(console.list(sre).isEmpty());
            assertThrows(SecurityException.class, () -> console.seedDraft("INC-4821", "checkout-api", payments));
            harness.inbox.saveInvestigation("INC-4821-inv", "INC-4821", "checkout-api", "complete", "webhook",
                    "{\"body\":\"draft\"}", "[{\"step\":\"metrics\"}]");
            assertThrows(SecurityException.class, () -> console.detail("INC-4821", payments));
            assertTrue(String.valueOf(console.detail("INC-4821", sre).get("investigation")).contains("checkout-api"));
            console.seedDraft("INC-4821", "checkout-api", sre);
            console.edit("INC-4821", "checkout-api", "Edited report for INC-4821 pool restore", sre);
            assertThrows(IllegalStateException.class, () -> console.saveToKb("INC-4821", sre));
            console.approve("INC-4821", sre);
            Map<String, Object> saved = console.saveToKb("INC-4821", sre);
            assertEquals(Boolean.TRUE, saved.get("indexed"));
            Map<String, Object> postmortem = console.postmortem("INC-4821", "checkout-api", sre);
            assertTrue(String.valueOf(postmortem.get("body")).toLowerCase().contains("blameless"));
            store.close();
        }
    }

    @Test
    void botPostsToMockSlackAndTeamsAndKeepsFollowUpReadOnly() throws Exception {
        try (Harness harness = harness(true)) {
            harness.config.bot.enabled = true;
            harness.config.bot.slackApiBase = "http://slack.test";
            harness.config.bot.teamsApiBase = "http://teams.test";
            harness.config.slack.botToken = "xoxb-test";
            FixtureTransport transport = new FixtureTransport()
                    .onBody("POST", "/api/conversations.create", "{\"ok\":true,\"channel\":{\"id\":\"C1\"}}")
                    .onBody("POST", "/api/chat.postMessage", "{\"ok\":true,\"ts\":\"1.2\"}")
                    .onBody("POST", "/teams/lumen-ops/channels", "{\"id\":\"ch-1\"}")
                    .onBody("POST", "/messages", "{\"id\":\"m-1\"}");
            IncidentBot bot = new IncidentBot(harness.config, new JsonHttp(transport, new SecretRedactor()),
                    harness.facade, null, harness.audit);
            Map<String, Object> posted = bot.onIncident("INC-4821", "checkout-api", "latency", "triggered",
                    "draft for alex@examplecorp.com");
            assertEquals(Boolean.TRUE, posted.get("posted"));
            Map<String, Object> follow = bot.followUp("INC-4821", "checkout-api", "why is checkout slow");
            assertEquals(Boolean.TRUE, follow.get("readOnly"));
            assertTrue(String.valueOf(follow.get("answer")).length() > 0);

            harness.config.writesEnabled = false;
            Map<String, Object> skipped = bot.onIncident("INC-4821", "checkout-api", "latency", "resolved", "done");
            assertEquals(Boolean.FALSE, skipped.get("posted"));
            assertEquals(Boolean.FALSE, bot.reply("INC-4821", "C1", "1.2", "answer").get("posted"));
        }
    }

    @Test
    void botRepliesInTheThreadAndHonoursDisabledWritesAndApprovals() throws Exception {
        try (Harness harness = harness(true)) {
            harness.config.bot.enabled = true;
            harness.config.bot.createChannels = false;
            harness.config.bot.slackApiBase = "http://slack.test";
            harness.config.bot.teamsApiBase = "http://teams.test";
            FixtureTransport transport = new FixtureTransport()
                    .onBody("POST", "/api/chat.postMessage", "{\"ok\":true,\"ts\":\"2.2\"}")
                    .onBody("POST", "/messages", "{\"id\":\"m-2\"}");
            IncidentBot bot = new IncidentBot(harness.config, new JsonHttp(transport, new SecretRedactor()),
                    harness.facade, null, harness.audit);
            Map<String, Object> reply = bot.reply("INC-4821", "C1", "1.2", "pool exhausted for alex@examplecorp.com");
            assertEquals(Boolean.TRUE, reply.get("posted"));
            assertFalse(String.valueOf(reply).contains("alex@examplecorp.com"));

            harness.config.bot.enabled = false;
            assertEquals("bot disabled", bot.reply("INC-4821", "C1", "1.2", "answer").get("reason"));
            harness.config.bot.enabled = true;

            harness.config.security.approvals.required = true;
            try (SecurityRuntime security = new SecurityRuntime(harness.config, harness.http, new SecretRedactor(), true)) {
                IncidentBot gated = new IncidentBot(harness.config, new JsonHttp(transport, new SecretRedactor()),
                        harness.facade, security.approvals, security.audit);
                Map<String, Object> preview = gated.reply("INC-4821", "", "", "answer");
                assertEquals(Boolean.TRUE, preview.get("dryRun"));
            }

            FixtureTransport broken = new FixtureTransport()
                    .onStatus("POST", "/api/chat.postMessage", 500, "{\"ok\":false}");
            IncidentBot failing = new IncidentBot(harness.config, new JsonHttp(broken, new SecretRedactor()),
                    harness.facade, null, harness.audit);
            harness.config.bot.teamsApiBase = "";
            Map<String, Object> failed = failing.reply("INC-4821", "C1", "", "answer");
            assertEquals(Boolean.FALSE, failed.get("posted"));
        }
    }

    @Test
    void botPreviewWhenApprovalsAreRequired() throws Exception {
        try (Harness harness = harness(true)) {
            harness.config.bot.enabled = true;
            harness.config.security.approvals.required = true;
            harness.config.bot.slackApiBase = "http://slack.test";
            try (SecurityRuntime security = new SecurityRuntime(harness.config, harness.http, new SecretRedactor(), true)) {
                IncidentBot bot = new IncidentBot(harness.config, harness.http, harness.facade, security.approvals, security.audit);
                Map<String, Object> preview = bot.onIncident("INC-4821", "checkout-api", "latency", "triggered", "draft");
                assertEquals(Boolean.TRUE, preview.get("dryRun"));
                assertTrue(String.valueOf(preview.get("pendingActionId")).length() > 8);
            }
        }
    }

    @Test
    void consoleHttpRequiresAuthWhenOidcIsOnAndServesTheReviewPages() throws Exception {
        try (Harness harness = harness(true)) {
            harness.config.httpHost = "127.0.0.1";
            harness.config.httpPort = 0;
            harness.config.transport = "http";
            ReviewStore store = new ReviewStore(harness.config);
            PostmortemService postmortems = new PostmortemService(harness.config, harness.facade);
            ConsoleService console = new ConsoleService(harness.config, harness.inbox, store, harness.facade,
                    postmortems, harness.kb, harness.audit);
            harness.facade.attachV060(postmortems, console, null);
            try (SecurityRuntime security = new SecurityRuntime(harness.config, harness.http, new SecretRedactor(), true)) {
                McpToolFactory tools = new McpToolFactory(harness.facade, harness.config, new SecretRedactor(), security);
                McpServers.RunningHttp server = McpServers.startHttp(harness.config, tools, security, null, console, null);
                try {
                    HttpClient client = HttpClient.newHttpClient();
                    HttpResponse<String> page = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/console")).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, page.statusCode());
                    assertTrue(page.body().contains("INC-4821") || page.body().contains("Investigations"), page.body());
                    HttpResponse<String> detail = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port()
                                            + "/console/investigations/INC-4821?service=checkout-api")).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, detail.statusCode());
                    assertTrue(detail.body().contains("Report draft"), detail.body());
                    HttpResponse<String> edited = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/console/investigations/INC-4821/edit"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"service\":\"checkout-api\",\"body\":\"reviewed pool restore\"}")).build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, edited.statusCode());
                    HttpResponse<String> approved = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/console/investigations/INC-4821/approve"))
                            .POST(HttpRequest.BodyPublishers.noBody()).build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, approved.statusCode());
                    HttpResponse<String> saved = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/console/investigations/INC-4821/save"))
                            .POST(HttpRequest.BodyPublishers.noBody()).build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, saved.statusCode(), saved.body());
                    HttpResponse<String> postmortem = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port()
                                            + "/console/investigations/INC-4821/postmortem?service=checkout-api")).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, postmortem.statusCode());
                    assertTrue(postmortem.body().toLowerCase().contains("blameless")
                            || postmortem.body().toLowerCase().contains("postmortem"), postmortem.body());
                } finally {
                    server.stop();
                    store.close();
                }
            }

            harness.config.security.oidc.enabled = true;
            harness.config.security.oidc.issuer = "http://127.0.0.1:9";
            harness.config.security.oidc.audience = "oncall-lens";
            harness.config.security.oidc.jwksUri = "http://127.0.0.1:9/jwks";
            harness.config.httpPort = 0;
            try (SecurityRuntime security = new SecurityRuntime(harness.config, harness.http, new SecretRedactor(), true)) {
                McpToolFactory tools = new McpToolFactory(harness.facade, harness.config, new SecretRedactor(), security);
                ConsoleService console2 = new ConsoleService(harness.config, harness.inbox, new ReviewStore(harness.config),
                        harness.facade, postmortems, harness.kb, harness.audit);
                McpServers.RunningHttp locked = McpServers.startHttp(harness.config, tools, security, null, console2, null);
                try {
                    HttpResponse<String> denied = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + locked.port() + "/console")).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(401, denied.statusCode());
                } finally {
                    locked.stop();
                }
            }
        }
    }

    @Test
    void benchmarkRunnerScoresInventedCasesAndLeavesHolmesPending() throws Exception {
        Path cases = Path.of("benchmark/cases.json");
        if (!Files.isRegularFile(cases)) {
            cases = temp.resolve("cases.json");
            Files.writeString(cases, """
                    [{"id":"B-POOL","service":"checkout-api","title":"Redis pool exhausted","needle":"pool"},
                     {"id":"B-UNKNOWN","service":"checkout-api","title":"unexplained blip with no matching phrase","needle":"unknown"}]
                    """);
        }
        Map<String, Object> result = BenchmarkRunner.run(cases, temp);
        assertEquals("pending", result.get("holmesGpt"));
        assertTrue(((Number) result.get("cases")).intValue() >= 2);
        assertTrue(((Number) result.get("named")).intValue() >= 1);
        if (((Number) result.get("cases")).intValue() >= 30) {
            assertEquals(result.get("cases"), result.get("named"));
        }
    }

    @Test
    void facadeV060MethodsCoverAttachedAndFallbackPaths() throws Exception {
        try (Harness harness = harness(true)) {
            Map<String, Object> lazy = harness.facade.generatePostmortem("INC-4821", "checkout-api", 90, "markdown");
            assertTrue(String.valueOf(lazy.get("body")).toLowerCase().contains("blameless"));
            Map<String, Object> fallback = harness.facade.botFollowUp(null, "", null);
            assertEquals(Boolean.TRUE, fallback.get("readOnly"));
            assertThrows(IllegalStateException.class,
                    () -> harness.facade.notifyIncidentChannel("INC-4821", "checkout-api", "latency", "triggered", "draft"));

            ReviewStore store = new ReviewStore(harness.config);
            PostmortemService postmortems = new PostmortemService(harness.config, harness.facade);
            ConsoleService console = new ConsoleService(harness.config, harness.inbox, store, harness.facade,
                    postmortems, harness.kb, harness.audit);
            harness.config.bot.enabled = true;
            harness.config.bot.slackApiBase = "http://slack.test";
            FixtureTransport transport = new FixtureTransport()
                    .onBody("POST", "/api/conversations.create", "{\"ok\":true}")
                    .onBody("POST", "/api/chat.postMessage", "{\"ok\":true,\"ts\":\"9.9\"}");
            IncidentBot bot = new IncidentBot(harness.config, new JsonHttp(transport, new SecretRedactor()),
                    harness.facade, null, harness.audit);
            harness.facade.attachV060(postmortems, console, bot);
            Map<String, Object> attached = harness.facade.generatePostmortem("INC-4821", "checkout-api", 60, null);
            assertTrue(String.valueOf(attached.get("cause")).length() > 0);
            Map<String, Object> followed = harness.facade.botFollowUp("INC-4821", "checkout-api", "redis pool");
            assertEquals(Boolean.TRUE, followed.get("readOnly"));
            Map<String, Object> posted = harness.facade.notifyIncidentChannel(
                    "INC-4821", "checkout-api", "latency", "triggered", "draft");
            assertEquals(Boolean.TRUE, posted.get("posted"));
            harness.facade.executeWrite("bot_post", Map.of("incidentId", "INC-4821", "status", "updated"));
            harness.facade.executeWrite("notify_incident_channel", Map.of("incidentId", "INC-4821", "status", "resolved"));
            console.seedDraft("INC-4821", "checkout-api", Principal.localUser());
            console.approve("INC-4821", Principal.localUser());
            Map<String, Object> saved = harness.facade.executeWrite("save_report_to_kb", Map.of("incidentId", "INC-4821"));
            assertEquals(Boolean.TRUE, saved.get("indexed"));
            harness.config.writesEnabled = false;
            assertThrows(IllegalStateException.class,
                    () -> harness.facade.notifyIncidentChannel("INC-4821", "checkout-api", "latency", "triggered", "draft"));
            store.close();
        }
        try (Harness bare = harness(true)) {
            assertEquals(Boolean.FALSE, bare.facade.executeWrite("bot_post", Map.of()).get("ok"));
            assertEquals(Boolean.FALSE, bare.facade.executeWrite("save_report_to_kb", Map.of("incidentId", "x")).get("ok"));
        }
    }

    @Test
    void consoleAndBotHttpCoverFormsApprovalsAndServletErrors() throws Exception {
        try (Harness harness = harness(true)) {
            harness.config.httpHost = "127.0.0.1";
            harness.config.httpPort = 0;
            harness.config.bot.enabled = true;
            harness.config.bot.slackApiBase = "http://127.0.0.1:9";
            harness.inbox.saveInvestigation("INC-4821-inv", "INC-4821", "checkout-api", "complete", "webhook",
                    "{\"body\":\"draft\"}", "[{\"step\":\"metrics\"}]");
            ReviewStore store = new ReviewStore(harness.config);
            PostmortemService postmortems = new PostmortemService(harness.config, harness.facade);
            postmortems.setInbox(harness.inbox);
            try (SecurityRuntime security = new SecurityRuntime(harness.config, harness.http, new SecretRedactor(), true)) {
                ConsoleService console = new ConsoleService(harness.config, harness.inbox, store, harness.facade,
                        postmortems, harness.kb, security.audit, security.approvals);
                IncidentBot bot = new IncidentBot(harness.config, harness.http, harness.facade, security.approvals, security.audit);
                harness.facade.attachV060(postmortems, console, bot);
                McpToolFactory tools = new McpToolFactory(harness.facade, harness.config, new SecretRedactor(), security);
                McpServers.RunningHttp server = McpServers.startHttp(harness.config, tools, security, null, console, bot);
                HttpClient client = HttpClient.newHttpClient();
                try {
                    HttpResponse<String> api = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/console/api/investigations")).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, api.statusCode());
                    assertTrue(api.body().contains("INC-4821"), api.body());
                    HttpResponse<String> missing = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/console/nope")).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(404, missing.statusCode());
                    HttpResponse<String> form = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/console/investigations/INC-4821/edit"))
                            .header("Content-Type", "application/x-www-form-urlencoded")
                            .POST(HttpRequest.BodyPublishers.ofString("body=form+draft")).build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertTrue(form.statusCode() == 200 || form.statusCode() == 303, form.body());
                    assertTrue(form.body().contains("form draft") || form.body().contains("Investigation")
                            || form.headers().firstValue("Location").orElse("").contains("INC-4821"), form.body());
                    HttpResponse<String> early = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/console/investigations/INC-4821/save"))
                            .POST(HttpRequest.BodyPublishers.noBody()).build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(400, early.statusCode());
                    HttpResponse<String> unknownPost = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/console/investigations/INC-4821/nope"))
                            .POST(HttpRequest.BodyPublishers.ofString("x")).build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(404, unknownPost.statusCode());
                    HttpResponse<String> challenge = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/bot/slack"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"type\":\"url_verification\",\"challenge\":\"abc123\"}"))
                            .build(), HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, challenge.statusCode(), challenge.body());
                    assertTrue(challenge.body().contains("abc123"), challenge.body());
                    HttpResponse<String> follow = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/bot/slack"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"incidentId\":\"INC-4821\",\"service\":\"checkout-api\",\"event\":{\"text\":\"why slow\",\"channel\":\"inc-inc-4821\",\"thread_ts\":\"1.2\"}}"))
                            .build(), HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, follow.statusCode(), follow.body());
                    assertTrue(follow.body().contains("readOnly") || follow.body().contains("answer"), follow.body());
                    HttpResponse<String> notify = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/bot/notify"))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(
                                    "{\"incidentId\":\"INC-4821\",\"service\":\"checkout-api\",\"title\":\"latency\",\"status\":\"triggered\",\"report\":\"draft\"}"))
                            .build(), HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, notify.statusCode(), notify.body());
                    HttpResponse<String> botMissing = client.send(HttpRequest.newBuilder(
                                    URI.create("http://127.0.0.1:" + server.port() + "/bot/nope"))
                            .POST(HttpRequest.BodyPublishers.ofString("{}")).build(),
                            HttpResponse.BodyHandlers.ofString());
                    assertEquals(404, botMissing.statusCode());
                    Map<String, Object> generated = postmortems.generate("INC-4821", "checkout-api", 90, null);
                    assertTrue(String.valueOf(generated.get("body")).contains("Investigation recorded")
                            || String.valueOf(generated.get("body")).toLowerCase().contains("timeline"));
                } finally {
                    server.stop();
                }
            }
            harness.config.writesEnabled = false;
            ConsoleService disabled = new ConsoleService(harness.config, harness.inbox, store, harness.facade,
                    postmortems, harness.kb, harness.audit);
            disabled.seedDraft("INC-OFF", "checkout-api", Principal.localUser());
            disabled.approve("INC-OFF", Principal.localUser());
            assertThrows(IllegalStateException.class, () -> disabled.saveToKb("INC-OFF", Principal.localUser()));
            store.close();
        }
    }

    @Test
    void helpAndBenchmarkFlagsParse() {
        assertTrue(OncallLensApplication.Cli.parse(new String[]{"--benchmark"}).benchmark);
        assertEquals(Path.of("benchmark/cases.json"),
                OncallLensApplication.Cli.parse(new String[]{"--benchmark-cases", "benchmark/cases.json"}).benchmarkCases);
    }

    private Harness harness(boolean writes) {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.writesEnabled = writes;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.kb.includeConfluence = false;
        config.console.store = "reviews.sqlite";
        config.security.audit.sqlitePath = temp.resolve("audit.sqlite").toString();
        config.security.approvals.required = false;
        config.security.approvals.allowSelfApprove = true;
        SecretRedactor redactor = new SecretRedactor();
        JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor), redactor);
        ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
        KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
        kb.ingest();
        OpsFacade facade = new OpsFacade(config, registry, kb, new MetricsRegistry(config, http, Clock.systemUTC()));
        WebhookInbox inbox = new WebhookInbox(config);
        AuditLog audit = new AuditLog(config, new PiiRedactor(config, redactor, true));
        return new Harness(config, http, kb, facade, inbox, audit, registry);
    }

    private record Harness(AppConfig config, JsonHttp http, KnowledgeBase kb, OpsFacade facade, WebhookInbox inbox,
                           AuditLog audit, ConnectorRegistry registry) implements AutoCloseable {
        @Override
        public void close() {
            inbox.close();
            audit.close();
            kb.close();
            registry.close();
        }
    }
}
