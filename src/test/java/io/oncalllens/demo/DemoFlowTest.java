package io.oncalllens.demo;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.mcp.McpToolFactory;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.model.Models.RootCauseReport;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.tools.OpsFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoFlowTest {
    @TempDir
    Path temp;

    @Test
    void demoAlertsCorrelateAndSuggestRootCauses() {
        OpsFacade facade = demoFacade(false);
        @SuppressWarnings("unchecked")
        List<?> alerts = (List<?>) facade.listActiveAlerts("checkout-api", null, 180, 20).get("alerts");
        assertFalse(alerts.isEmpty());
        Map<String, Object> capped = facade.listActiveAlerts(null, null, 360, 1);
        assertEquals(1, ((List<?>) capped.get("alerts")).size());
        assertEquals(true, capped.get("truncated"));

        CorrelationReport correlation = facade.correlateIncident("checkout-api", 120, "INC-4821", "inc-4821");
        assertFalse(correlation.alerts().isEmpty());
        assertFalse(correlation.errors().isEmpty());
        assertFalse(correlation.changes().isEmpty());
        assertTrue(correlation.summary().toLowerCase().contains("checkout-api")
                || correlation.changes().getFirst().summary().toLowerCase().contains("redis"));

        RootCauseReport report = facade.suggestRootCauses("checkout-api", "INC-4821", "latency after deploy", 120);
        assertTrue(report.disclaimer().toLowerCase().contains("hypothes"));
        assertFalse(report.hypotheses().isEmpty());
        assertTrue(report.hypotheses().getFirst().confidence() < 1.0);
        assertFalse(report.relatedKnowledge().isEmpty());
        String joined = report.hypotheses().toString().toLowerCase() + report.relatedKnowledge().toString().toLowerCase();
        assertTrue(joined.contains("redis") || joined.contains("pool") || joined.contains("deploy"));
    }

    @Test
    void writeToolsStayHiddenUntilEnabled() {
        AppConfig config = demoConfig();
        config.writesEnabled = false;
        OpsFacade facade = demoFacade(false);
        McpToolFactory factory = new McpToolFactory(facade, config, new SecretRedactor());
        List<String> names = factory.tools().stream().map(t -> t.tool().name()).toList();
        assertTrue(names.contains("list_active_alerts"));
        assertTrue(names.contains("lookup_cmdb_ci"));
        assertTrue(names.contains("suggest_root_causes"));
        assertTrue(names.contains("investigate_incident"));
        assertTrue(names.contains("get_service_topology"));
        assertTrue(names.contains("find_similar_incidents"));
        @SuppressWarnings("unchecked")
        List<?> cis = (List<?>) facade.lookupCmdb("checkout-api").get("items");
        assertFalse(cis.isEmpty());
        assertFalse(names.contains("acknowledge_alert"));
        assertThrows(IllegalStateException.class, () -> facade.acknowledgeAlert("demo", "PD-4821"));
    }

    @Test
    void writeToolsAppearWhenEnabled() {
        AppConfig config = demoConfig();
        config.writesEnabled = true;
        OpsFacade facade = demoFacade(true);
        McpToolFactory factory = new McpToolFactory(facade, config, new SecretRedactor());
        List<String> names = factory.tools().stream().map(t -> t.tool().name()).toList();
        assertTrue(names.contains("acknowledge_alert"));
        Map<String, Object> result = facade.acknowledgeAlert("demo", "PD-4821");
        assertTrue(Boolean.TRUE.equals(result.get("ok")));
    }

    private OpsFacade demoFacade(boolean writes) {
        AppConfig config = demoConfig();
        config.writesEnabled = writes;
        SecretRedactor redactor = new SecretRedactor();
        JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor), redactor);
        ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
        KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
        kb.ingest();
        return new OpsFacade(config, registry, kb, new MetricsRegistry(config, http, Clock.systemUTC()));
    }

    private AppConfig demoConfig() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.kb.includeConfluence = false;
        return config;
    }
}
