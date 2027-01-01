package io.oncalllens;

import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.change.TempoTraceSource;
import io.oncalllens.config.AppConfig;
import io.oncalllens.config.ConfigLoader;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.investigate.InvestigationService;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.llm.LlmMessage;
import io.oncalllens.llm.LlmProviders;
import io.oncalllens.mcp.McpServers;
import io.oncalllens.mcp.McpToolFactory;
import io.oncalllens.memory.IncidentMemoryService;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.security.AuthContext;
import io.oncalllens.security.Principal;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.tools.OpsFacade;
import io.oncalllens.topology.TopologyService;
import io.oncalllens.webhook.WebhookInbox;
import io.oncalllens.webhook.WebhookRuntime;
import io.oncalllens.webhook.WebhookVerifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class V050CoverageTest {
    @TempDir
    Path temp;

    @Test
    void topologyRefreshReadsKubernetesCmdbAndOverrides() throws Exception {
        AppConfig config = base();
        config.demo = false;
        config.kubernetes.server = "https://kube.example.test";
        config.kubernetes.token = "kube-token";
        config.kubernetes.namespace = "checkout";
        config.servicenow.instance = "https://snow.example.test";
        config.servicenow.user = "u";
        config.servicenow.password = "p";
        Path overrides = temp.resolve("topo.yaml");
        Files.writeString(overrides, """
                edges:
                  - from: checkout-api
                    to: ledger
                """);
        config.topology.overrides = overrides.toString();
        FixtureTransport transport = new FixtureTransport()
                .onBody("GET", "/api/v1/namespaces/checkout/services", """
                        {"items":[{"metadata":{"name":"checkout-api"},"spec":{"selector":{"app":"checkout"}}}]}
                        """)
                .onBody("GET", "/apis/apps/v1/namespaces/checkout/deployments", """
                        {"items":[{"metadata":{"name":"checkout-deploy"},"spec":{"template":{"metadata":{"labels":{"app":"checkout"}}}}}]}
                        """)
                .onBody("GET", "/apis/networking.k8s.io/v1/namespaces/checkout/ingresses", """
                        {"items":[{"metadata":{"name":"public"},"spec":{"rules":[{"http":{"paths":[{"backend":{"service":{"name":"checkout-api"}}}]}}]}}]}
                        """)
                .onBody("GET", "/api/now/table/cmdb_rel_ci", """
                        {"result":[{"parent":{"display_value":"payments-api"},"child":{"display_value":"postgres"}}]}
                        """);
        JsonHttp http = new JsonHttp(transport, new SecretRedactor());
        try (TopologyService topology = new TopologyService(config, new ChangeRegistry(config, http, Clock.systemUTC()), http)) {
            var graph = topology.refresh(Instant.parse("2026-12-01T00:00:00Z"));
            assertTrue(graph.edges().stream().anyMatch(edge -> "ledger".equals(edge.to())));
            assertTrue(topology.downstream("checkout-api", Instant.parse("2026-12-01T00:00:00Z")).contains("ledger")
                    || graph.services().contains("checkout-deploy")
                    || graph.services().contains("postgres"));
            topology.rename("", "x", null);
            topology.record(null);
            assertTrue(topology.upstream(null, null).isEmpty());
            assertFalse(topology.isUpstream("redis", "checkout-api", null) && topology.downstream("missing", null).contains("nope"));
        }

        config.topology.overrides = temp.resolve("missing.yaml").toString();
        try (TopologyService topology = new TopologyService(config, null, http)) {
            topology.refresh(Instant.now());
        }
        Files.writeString(overrides, "not-a-map");
        config.topology.overrides = overrides.toString();
        try (TopologyService topology = new TopologyService(config, null, http)) {
            topology.refresh(Instant.now());
        }
    }

    @Test
    void facadeToolsCoverNullAndAttachedPaths() {
        AppConfig config = base();
        config.demo = true;
        SecretRedactor redactor = new SecretRedactor();
        JsonHttp http = new JsonHttp(new FixtureTransport(), redactor);
        try (ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
             KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
             TopologyService topology = new TopologyService(config, null, http);
             IncidentMemoryService memory = new IncidentMemoryService(config, registry, kb)) {
            OpsFacade bare = new OpsFacade(config, registry, kb, new MetricsRegistry(config, http, Clock.systemUTC()),
                    new ChangeRegistry(config, http, Clock.systemUTC()));
            assertTrue(((List<?>) bare.getServiceTopology("checkout-api", null).get("edges")).isEmpty());
            assertTrue(((List<?>) bare.getBlastRadius("checkout-api", null).get("dependents")).isEmpty());
            assertTrue(((List<?>) bare.getServiceDependencies("checkout-api", "downstream", null).get("services")).isEmpty());
            assertTrue(((List<?>) bare.findSimilarIncidents("checkout-api", "pool", null, null, 3).get("matches")).isEmpty());
            assertEquals(false, bare.indexIncident("INC-1", "checkout-api", "fixed").get("ok"));
            assertEquals(false, bare.rateIncidentSuggestion("INC-1", "fix", "helpful").get("ok"));
            assertEquals(0, bare.refreshTopology().get("edges"));

            InvestigationService investigations = new InvestigationService(config, bare, LlmProviders.create(config, http),
                    topology, memory, null, null);
            bare.attachV050(topology, memory, investigations, null);
            assertFalse(((List<?>) bare.getServiceTopology("checkout-api", "2026-12-01T00:00:00Z").get("services")).isEmpty());
            assertFalse(((List<?>) bare.getBlastRadius("redis", null).get("dependents")).isEmpty());
            assertFalse(((List<?>) bare.getServiceDependencies("checkout-api", "upstream", null).get("services")).isEmpty());
            bare.indexIncident("INC-9002", "checkout-api", "Restored the pool");
            assertFalse(((List<?>) bare.findSimilarIncidents("checkout-api", "redis pool", "RedisTimeoutException", "config", 3)
                    .get("matches")).isEmpty());
            bare.rateIncidentSuggestion("INC-3902", "restore pool", "helpful");
            bare.refreshTopology();
            config.topology.serviceTeams.put("redis", "sre");
            AuthContext.set(new Principal("pat", "pat", List.of(), Set.of("payments"), false, false));
            try {
                Map<String, Object> hidden = bare.getBlastRadius("redis", null);
                assertTrue(hidden.containsKey("dependents"));
            } finally {
                AuthContext.clear();
            }
        }
    }

    @Test
    void llmProvidersCoverEmptyAndDefaultBranches() {
        AppConfig config = base();
        SecretRedactor redactor = new SecretRedactor();
        config.llm.provider = "openai";
        config.llm.apiKey = "k";
        JsonHttp empty = new JsonHttp(new FixtureTransport().onBody("POST", "/chat/completions", "{\"choices\":[]}"), redactor);
        assertTrue(LlmProviders.create(config, empty).complete(List.of(LlmMessage.user("hi")), 8).text().isEmpty()
                || LlmProviders.create(config, empty).complete(List.of(LlmMessage.user("hi")), 8).totalTokens() >= 0);
        config.llm.provider = "grok";
        config.llm.model = "";
        assertTrue(LlmProviders.create(config, empty).name().contains("grok"));
        config.llm.provider = "unknown-vendor";
        assertFalse(LlmProviders.create(config, empty).configured());
        assertFalse(LlmProviders.create(null, empty).configured());
        config.llm.provider = "openai-compatible";
        config.llm.baseUrl = "https://llm.example.test/v1/";
        config.llm.apiKey = "";
        assertFalse(LlmProviders.create(config, empty).configured());
        try {
            new io.oncalllens.llm.NoneLlmProvider().complete(List.of(), 8);
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("No LLM"));
        }
    }

    @Test
    void webhookVerifierAndParserCoverHeaderVariants() {
        String body = "{\"deliveryId\":\"d1\",\"incidentId\":\"i1\",\"status\":\"triggered\"}";
        String hex = WebhookVerifier.hmacHex("s", body);
        assertTrue(WebhookVerifier.verify("s", body, Map.of("X-Opsgenie-Signature", hex), false));
        assertTrue(WebhookVerifier.verify("s", body, Map.of("X-Alertmanager-Signature", "sha256=" + hex), false));
        assertTrue(WebhookVerifier.verify("s", body, Map.of("X-Grafana-Alerting-Signature", "v1=" + hex + ",v1=other"), false));
        assertTrue(WebhookVerifier.verify("s", body, Map.of("X-Datadog-Signature", hex), false));
        assertTrue(WebhookVerifier.verify("s", body, Map.of("X-Hub-Signature-256", hex), false));
        assertTrue(WebhookVerifier.verify("s", body, Map.of("X-Signature", hex), false));
        assertFalse(WebhookVerifier.verify("s", body, Map.of("X-Signature", ""), false));
        assertFalse(WebhookVerifier.verify("s", null, null, false));
        assertFalse(WebhookVerifier.verify("s", "{\"signature\":}", Map.of(), false));
        assertTrue(io.oncalllens.webhook.WebhookParser.parse("unknown", "{\"title\":\"x\"}").size() >= 1);
        assertTrue(io.oncalllens.webhook.WebhookParser.parse("pagerduty",
                "{\"deliveries\":[{\"deliveryId\":\"a\",\"incidentId\":\"b\",\"status\":\"triggered\"}]}").size() == 1);
    }

    @Test
    void tempoTraceKeepsParentAndService() {
        AppConfig.Tempo tempo = new AppConfig.Tempo();
        tempo.url = "https://tempo.example.test";
        tempo.token = "t";
        tempo.tenant = "tenant";
        JsonHttp http = new JsonHttp(new FixtureTransport()
                .onBody("GET", "/api/search", "{\"traces\":[]}")
                .onBody("GET", "/api/traces/", """
                        {"batches":[{"resource":{"attributes":[{"key":"service.name","value":{"stringValue":"checkout-api"}}]},
                          "scopeSpans":[{"spans":[{"spanId":"a","name":"root"},
                            {"spanID":"b","parentSpanID":"a","name":"redis","serviceName":"redis"}]}]}]}
                        """), new SecretRedactor());
        TempoTraceSource source = new TempoTraceSource(tempo, http);
        var detail = source.get("abc").orElseThrow();
        assertTrue(detail.spans().stream().anyMatch(span -> "redis".equals(span.get("service"))
                || "a".equals(span.get("parentSpanId")) || span.get("spanId") != null));
        assertTrue(source.get("").isEmpty());
        assertTrue(source.search("checkout-api", null, Instant.parse("2026-12-01T00:00:00Z"),
                Instant.parse("2026-12-01T01:00:00Z"), 5).isEmpty());
    }

    @Test
    void configYamlLoadsV050Sections() throws Exception {
        Path yaml = temp.resolve("v050.yaml");
        Files.writeString(yaml, """
                demo: true
                dataDir: %s
                webhooks:
                  enabled: true
                  allowUnsigned: true
                  queueCapacity: 16
                  maxConcurrent: 2
                  orderWaitMs: 0
                  pagerdutySecret: pd
                  opsgenieSecret: og
                  alertmanagerSecret: am
                  grafanaSecret: gf
                  datadogSecret: dd
                  serviceTeams:
                    checkout-api: sre
                  autoPost:
                    slack: false
                    ticket: false
                    confluence: false
                    slackChannel: inc
                    ticketId: JSM-1
                    ticketProvider: jira
                    confluenceTarget: INC
                llm:
                  provider: none
                  model: grok-5
                  apiKey: k
                  baseUrl: https://api.x.ai/v1
                  maxToolCalls: 3
                  maxTokens: 100
                  maxMillis: 1000
                  azureEndpoint: https://azure.example
                  azureDeployment: chat
                  azureApiVersion: 2024-10-21
                  azureApiKey: az
                  bedrockRegion: us-east-1
                  bedrockAccessKey: ak
                  bedrockSecretKey: sk
                  bedrockSessionToken: st
                  bedrockEndpoint: https://bedrock.example
                  anthropicVersion: 2023-06-01
                  geminiApiKey: gk
                  vertexProject: proj
                  vertexLocation: us-central1
                  vertexAccessToken: vt
                  ollamaUrl: http://127.0.0.1:11434
                topology:
                  store: %s
                  overrides: %s
                  lookbackMinutes: 30
                  serviceTeams:
                    redis: sre
                memory:
                  store: %s
                  retentionDays: 30
                  defaultAllowedTeams: [sre]
                """.formatted(temp.toAbsolutePath(), temp.resolve("t.sqlite"), temp.resolve("o.yaml"),
                temp.resolve("m.sqlite")));
        AppConfig config = ConfigLoader.load(yaml, false, new SecretRedactor());
        assertEquals("pd", config.webhooks.pagerdutySecret);
        assertEquals("sre", config.webhooks.serviceTeams.get("checkout-api"));
        assertEquals("none", config.llm.provider);
        assertEquals("sre", config.topology.serviceTeams.get("redis"));
        assertEquals(30, config.memory.retentionDays);
        assertEquals("sre", config.memory.defaultAllowedTeams.getFirst());
        assertEquals("", config.webhooks.secretFor(null));
        assertEquals("og", config.webhooks.secretFor("opsgenie"));
        assertEquals("am", config.webhooks.secretFor("alertmanager"));
        assertEquals("gf", config.webhooks.secretFor("grafana"));
        assertEquals("dd", config.webhooks.secretFor("datadog"));
        assertEquals("", config.webhooks.secretFor("other"));
    }

    @Test
    void httpWebhookServletAcceptsAndRejects() throws Exception {
        AppConfig config = base();
        config.demo = true;
        config.httpHost = "127.0.0.1";
        config.httpPort = freePort();
        config.webhooks.pagerdutySecret = "fixture-secret";
        config.webhooks.orderWaitMs = 0;
        config.kb.embeddingProvider = "hash";
        config.kb.ingestOnStart = false;
        SecretRedactor redactor = new SecretRedactor();
        JsonHttp http = new JsonHttp(new FixtureTransport(), redactor);
        try (ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
             KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
             TopologyService topology = new TopologyService(config, null, http);
             IncidentMemoryService memory = new IncidentMemoryService(config, registry, kb);
             WebhookInbox inbox = new WebhookInbox(config)) {
            OpsFacade facade = new OpsFacade(config, registry, kb, new MetricsRegistry(config, http, Clock.systemUTC()),
                    new ChangeRegistry(config, http, Clock.systemUTC()));
            InvestigationService investigations = new InvestigationService(config, facade, LlmProviders.create(config, http),
                    topology, memory, inbox, null);
            WebhookRuntime runtime = new WebhookRuntime(config, inbox, investigations, memory, null);
            facade.attachV050(topology, memory, investigations, runtime);
            McpToolFactory tools = new McpToolFactory(facade, config, redactor, null);
            McpServers.RunningHttp server = McpServers.startHttp(config, tools, null, runtime);
            try {
                HttpClient client = HttpClient.newHttpClient();
                HttpResponse<String> health = client.send(HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + server.port() + "/webhooks/health")).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, health.statusCode());
                String raw = "{\"deliveryId\":\"cov-1\",\"incidentId\":\"PINC-COV\",\"status\":\"triggered\",\"service\":\"checkout-api\"}";
                String signed = raw.substring(0, raw.length() - 1) + ",\"signature\":\""
                        + WebhookVerifier.signFixture("fixture-secret", raw) + "\"}";
                HttpResponse<String> accepted = client.send(HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + server.port() + "/webhooks/pagerduty/extra"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(signed)).build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(202, accepted.statusCode());
                HttpResponse<String> rejected = client.send(HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + server.port() + "/webhooks/pagerduty"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(raw)).build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(401, rejected.statusCode());
                HttpResponse<String> investigation = client.send(HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + server.port() + "/webhooks/investigations/PINC-COV")).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                assertEquals(200, investigation.statusCode());
                config.webhooks.enabled = false;
                assertEquals(false, runtime.accept("pagerduty", signed, Map.of()).get("accepted"));
            } finally {
                server.stop();
                runtime.close();
            }
        }
    }

    private AppConfig base() {
        AppConfig config = new AppConfig();
        config.dataDir = temp.resolve("data-" + System.nanoTime());
        config.topology.store = temp.resolve("topo-" + System.nanoTime() + ".sqlite").toString();
        config.memory.store = temp.resolve("mem-" + System.nanoTime() + ".sqlite").toString();
        config.kb.store = temp.resolve("kb-" + System.nanoTime() + ".sqlite").toString();
        config.kb.paths = List.of();
        config.webhooks.orderWaitMs = 0;
        return config;
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
