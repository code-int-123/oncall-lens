package io.oncalllens;

import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.investigate.InvestigationService;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.llm.LlmProviders;
import io.oncalllens.memory.IncidentMemoryService;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.tools.OpsFacade;
import io.oncalllens.topology.TopologyService;
import io.oncalllens.webhook.WebhookInbox;
import io.oncalllens.webhook.WebhookRuntime;
import io.oncalllens.webhook.WebhookVerifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class V050InvestigationTest {
    @TempDir
    Path temp;

    @Test
    void deterministicInvestigationAndWebhookReceiver() throws Exception {
        AppConfig config = demo();
        SecretRedactor redactor = new SecretRedactor();
        JsonHttp http = new JsonHttp(new FixtureTransport(), redactor);
        try (ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
             KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
             TopologyService topology = new TopologyService(config, new ChangeRegistry(config, http, Clock.systemUTC()), http);
             IncidentMemoryService memory = new IncidentMemoryService(config, registry, kb);
             WebhookInbox inbox = new WebhookInbox(config)) {
            kb.ingest();
            OpsFacade facade = new OpsFacade(config, registry, kb, new MetricsRegistry(config, http, Clock.systemUTC()),
                    new ChangeRegistry(config, http, Clock.systemUTC()));
            InvestigationService investigations = new InvestigationService(config, facade, LlmProviders.create(config, http),
                    topology, memory, inbox, null);
            facade.attachV050(topology, memory, investigations, null);
            Map<String, Object> result = facade.investigateIncident("INC-4821", "checkout-api", "redis pool latency");
            assertEquals("deterministic", result.get("mode"));
            assertTrue(String.valueOf(result.get("report")).contains("checkout-api")
                    || String.valueOf(result.get("hypotheses")).length() > 2);
            assertTrue(result.get("audit") instanceof List<?> trail && trail.size() >= 5);

            config.llm.provider = "openai";
            config.llm.apiKey = "k";
            config.llm.baseUrl = "https://llm.example.test/v1";
            config.llm.maxToolCalls = 3;
            JsonHttp llmHttp = new JsonHttp(new FixtureTransport().onBody("POST", "/chat/completions",
                    "{\"choices\":[{\"message\":{\"content\":\"{\\\"tool\\\":\\\"acknowledge_alert\\\",\\\"args\\\":{}}\"}}]}"), redactor);
            InvestigationService rejecting = new InvestigationService(config, facade, LlmProviders.create(config, llmHttp),
                    topology, memory, inbox, null);
            Map<String, Object> fallback = rejecting.investigate("INC-4821", "checkout-api", "latency");
            assertTrue(List.of("fallback", "deterministic", "llm", "partial").contains(String.valueOf(fallback.get("mode"))));
            assertTrue(String.valueOf(fallback.get("audit")).contains("rejected_tool")
                    || String.valueOf(fallback.get("mode")).contains("fallback")
                    || String.valueOf(fallback.get("mode")).contains("partial"));

            JsonHttp okHttp = new JsonHttp(new FixtureTransport().onBody("POST", "/chat/completions",
                    "{\"choices\":[{\"message\":{\"content\":\"{\\\"hypotheses\\\":[{\\\"title\\\":\\\"Redis pool\\\",\\\"confidence\\\":0.7,\\\"evidence\\\":[\\\"timeout\\\"],\\\"rationale\\\":\\\"pool\\\"}]}\"}}]}"), redactor);
            InvestigationService reasoned = new InvestigationService(config, facade, LlmProviders.create(config, okHttp),
                    topology, memory, inbox, null);
            Map<String, Object> llm = reasoned.investigate("INC-4821", "checkout-api", "latency");
            assertEquals("llm", llm.get("mode"));
            assertTrue(String.valueOf(llm.get("hypotheses")).contains("Redis pool"));

            config.webhooks.pagerdutySecret = "fixture-secret";
            config.webhooks.orderWaitMs = 0;
            config.webhooks.allowUnsigned = false;
            try (WebhookRuntime runtime = new WebhookRuntime(config, inbox, investigations, memory, null)) {
                String bad = "{\"deliveryId\":\"deliv-bad\",\"incidentId\":\"PINC-FIX-1\",\"status\":\"triggered\",\"signature\":\"sha256=not-the-body\"}";
                Map<String, Object> rejected = runtime.accept("pagerduty", bad, Map.of());
                assertEquals(false, rejected.get("accepted"));

                String raw = "{\"deliveryId\":\"deliv-100\",\"incidentId\":\"PINC-FIX-1\",\"status\":\"triggered\",\"occurredAt\":\"2026-12-01T00:00:00Z\",\"service\":\"checkout-api\"}";
                String signed = raw.substring(0, raw.length() - 1) + ",\"signature\":\""
                        + WebhookVerifier.signFixture("fixture-secret", raw) + "\"}";
                Map<String, Object> accepted = runtime.accept("pagerduty", signed, Map.of());
                assertEquals(true, accepted.get("accepted"));
                Map<String, Object> dup = runtime.accept("pagerduty", signed, Map.of());
                assertTrue(String.valueOf(dup.get("duplicates")).contains("deliv-100"));
                runtime.drain();
                Thread.sleep(300);
                assertTrue(runtime.deliveryCount() >= 1);
                assertTrue(runtime.investigation("PINC-FIX-1").contains("PINC-FIX-1")
                        || runtime.investigation("PINC-FIX-1").contains("found"));

                String later = "{\"deliveryId\":\"deliv-2\",\"incidentId\":\"PINC-FIX-2\",\"status\":\"acknowledged\",\"occurredAt\":\"2026-12-01T00:05:00Z\"}";
                String earlier = "{\"deliveryId\":\"deliv-1\",\"incidentId\":\"PINC-FIX-2\",\"status\":\"triggered\",\"occurredAt\":\"2026-12-01T00:00:00Z\"}";
                runtime.accept("pagerduty", sign(later), Map.of());
                runtime.accept("pagerduty", sign(earlier), Map.of());
                runtime.drain();
                Thread.sleep(400);
                assertEquals("acknowledged", runtime.latestStatus("PINC-FIX-2"));

                for (int i = 1; i <= 3; i++) {
                    String burst = "{\"deliveryId\":\"burst-" + i + "\",\"incidentId\":\"PINC-FIX-9\",\"status\":\""
                            + (i == 3 ? "acknowledged" : "triggered") + "\"}";
                    assertEquals(true, runtime.accept("pagerduty", sign(burst), Map.of()).get("accepted"));
                }
                runtime.drain();
                assertTrue(runtime.deliveryCount() >= 5);
            }
        }
    }

    private static String sign(String raw) {
        return raw.substring(0, raw.length() - 1) + ",\"signature\":\""
                + WebhookVerifier.signFixture("fixture-secret", raw) + "\"}";
    }

    private AppConfig demo() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.kb.includeConfluence = false;
        config.topology.store = temp.resolve("topology.sqlite").toString();
        config.memory.store = temp.resolve("incidents.sqlite").toString();
        config.webhooks.orderWaitMs = 0;
        config.llm.maxMillis = 5_000;
        return config;
    }
}
