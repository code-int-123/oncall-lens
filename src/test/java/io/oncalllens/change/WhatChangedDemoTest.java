package io.oncalllens.change;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.mcp.McpToolFactory;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.tools.OpsFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WhatChangedDemoTest {
    @TempDir
    Path temp;

    @Test
    void demoWhatChangedFeedsReportsAndTools() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.kb.includeConfluence = false;
        SecretRedactor redactor = new SecretRedactor();
        JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor), redactor);
        ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
        KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
        kb.ingest();
        ChangeRegistry changes = new ChangeRegistry(config, http, Clock.systemUTC());
        OpsFacade facade = new OpsFacade(config, registry, kb, new MetricsRegistry(config, http, Clock.systemUTC()), changes);

        @SuppressWarnings("unchecked")
        Map<String, Object> timeline = facade.whatChanged(List.of("checkout-api"), 180, null, null);
        assertFalse(((List<?>) timeline.get("changes")).isEmpty());
        assertFalse(((List<?>) timeline.get("traces")).isEmpty());

        var correlation = facade.correlateIncident("checkout-api", 120, "INC-4821", "inc-4821");
        assertFalse(correlation.traces().isEmpty());
        assertTrue(correlation.changes().stream().anyMatch(item -> item.summary().toLowerCase().contains("redis")
                || item.kind().contains("rollout") || item.provider().equals("github")));

        @SuppressWarnings("unchecked")
        Map<String, Object> report = facade.generateIncidentReport("INC-4821", "checkout-api", 120, "inc-4821", "markdown");
        String body = String.valueOf(report.get("body"));
        assertTrue(body.contains("[trace]") || body.contains("[change]") || body.toLowerCase().contains("replicaset"));

        McpToolFactory factory = new McpToolFactory(facade, config, redactor);
        List<String> names = factory.tools().stream().map(tool -> tool.tool().name()).toList();
        assertTrue(names.contains("what_changed"));
        assertTrue(names.contains("search_traces"));
        assertTrue(names.contains("get_trace"));
        kb.close();
    }
}
