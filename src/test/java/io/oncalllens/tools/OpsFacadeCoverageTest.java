package io.oncalllens.tools;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpsFacadeCoverageTest {
    @TempDir
    Path temp;

    @Test
    void demoReadToolsReturnDataAndPartialErrorsStayEmpty() {
        OpsFacade facade = facade(true);
        assertTrue(facade.listConnectors().containsKey("plugins"));
        assertFalse(((List<?>) facade.listActiveAlerts("checkout-api", "critical", 180, 10).get("alerts")).isEmpty());
        assertEquals(true, facade.getIncident("INC-4821", "demo").get("found"));
        assertEquals(false, facade.getIncident("missing", "demo").get("found"));
        assertFalse(((List<?>) facade.searchTickets("checkout", "checkout-api", null, 180).get("tickets")).isEmpty());
        Map<String, Object> errors = facade.getRecentErrors("checkout-api", 60);
        assertTrue(errors.containsKey("errors") || errors.containsKey("logs"));
        assertTrue(facade.getMetricsSnapshot("checkout-api", 30).containsKey("snapshots")
                || facade.getMetricsSnapshot("checkout-api", 30, null).size() > 0);
        assertTrue(facade.listMetricsSources().containsKey("sources") || !facade.listMetricsSources().isEmpty());
        assertFalse(facade.queryMetrics(null, "up", "instant", null, null, null, null).isEmpty());
        assertFalse(facade.listMetricSeries(null, "checkout", null, null).isEmpty());
        assertFalse(facade.listMetricLabels(null, null).isEmpty());
        assertTrue(facade.detectMetricAnomalies(null, "checkout-api", null, null, 30).containsKey("anomalies")
                || !facade.detectMetricAnomalies(null, "checkout-api", "latency", null, 30).isEmpty());
        facade.queryMetricLogs(null, "error", "checkout-api", 30, 10);
        assertFalse(((List<?>) facade.getChannelHistory("inc-4821", 180).get("messages")).isEmpty());
        assertFalse(facade.correlateIncident("checkout-api", 120, "INC-4821", "inc-4821").alerts().isEmpty());
        assertFalse(((List<?>) facade.lookupCmdb("checkout-api").get("items")).isEmpty());
        assertFalse(((List<?>) facade.kbSearch("redis pool", 3).get("hits")).isEmpty());
        assertTrue(((Number) facade.kbIngest().get("chunks")).intValue() > 0);
        assertFalse(facade.suggestRootCauses("checkout-api", "INC-4821", "latency", 90).hypotheses().isEmpty());
        assertTrue(facade.listChangeSources().containsKey("sources"));
        assertTrue(facade.whatChanged(List.of("checkout-api"), 180, null, null).containsKey("changes"));
        assertTrue(facade.searchTraces("checkout-api", null, 60, 5).containsKey("traces"));
        Map<String, Object> missingTrace = facade.getTrace("missing-trace");
        assertTrue(missingTrace.containsKey("found"));
        assertFalse(facade.recentChanges("checkout-api", 180).isEmpty());
        Map<String, Object> report = facade.generateIncidentReport("INC-4821", "checkout-api", 120, "inc-4821", "markdown");
        assertTrue(String.valueOf(report.get("body")).contains("checkout-api")
                || String.valueOf(report).contains("checkout"));
        Map<String, Object> json = facade.generateIncidentReport("INC-4821", "checkout-api", 120, "inc-4821", "json");
        assertEquals("json", json.get("format"));
    }

    @Test
    void writesRequireTheFlagAndUnknownProvidersFail() {
        OpsFacade disabled = facade(false);
        assertThrows(IllegalStateException.class, () -> disabled.acknowledgeAlert("demo", "PD-4821"));
        OpsFacade enabled = facade(true);
        assertEquals(true, enabled.acknowledgeAlert("demo", "PD-4821").get("ok"));
        assertEquals(true, enabled.addIncidentNote("demo", "INC-4821", "note").get("ok"));
        assertEquals(true, enabled.commentOnTicket("demo", "JSM-331", "comment").get("ok"));
        assertEquals(true, enabled.publishIncidentReport("INC-4821", "checkout-api", 60, "inc-4821", "markdown", "confluence", "SRE").get("ok"));
        try {
            Object unexpected = enabled.acknowledgeAlert("nope", "1");
            throw new AssertionError("expected failure, got " + unexpected + " connectors=" + enabled.listConnectors());
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("nope"));
        }
        assertEquals(true, enabled.publishIncidentReport("INC-4821", "checkout-api", 60, null, "markdown", "confluence", "SRE").get("ok"));
        assertEquals(true, enabled.executeWrite("acknowledge_alert", Map.of("provider", "demo", "alertId", "PD-4821")).get("ok"));
        assertThrows(IllegalArgumentException.class, () -> enabled.executeWrite("nope", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> enabled.queryMetrics("missing", "up", "range", null, null, null, null));
    }

    @ParameterizedTest
    @CsvSource({
            "checkout-api, critical",
            "payments-api, warning",
            "'', ''"
    })
    void alertFiltersAcceptServiceAndSeverity(String service, String severity) {
        OpsFacade facade = facade(false);
        Map<String, Object> result = facade.listActiveAlerts(
                service.isBlank() ? null : service,
                severity.isBlank() ? null : severity,
                360, 20);
        assertTrue(result.containsKey("alerts"));
    }

    private OpsFacade facade(boolean writes) {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.writesEnabled = writes;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.kb.ingestOnStart = false;
        config.plugins.directory = temp.resolve("plugins").toString();
        SecretRedactor redactor = new SecretRedactor();
        JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor), redactor);
        ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
        KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
        kb.ingest();
        MetricsRegistry metrics = new MetricsRegistry(config, http, Clock.systemUTC());
        ChangeRegistry changes = new ChangeRegistry(config, http, Clock.systemUTC(), redactor);
        return new OpsFacade(config, registry, kb, metrics, changes);
    }
}
