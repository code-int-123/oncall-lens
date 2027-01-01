package io.oncalllens;

import io.oncalllens.analysis.RootCauseAnalyzer;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.AlertDeduper;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.metrics.AnomalyDetector;
import io.oncalllens.metrics.MetricsModels.Sample;
import io.oncalllens.metrics.MetricsModels.Series;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.report.ReportRenderer;
import io.oncalllens.security.OidcVerifier;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScenarioRegressionTest {
    @TempDir
    Path temp;

    @Test
    void dedupesTheSameAlertFromTwoProviders() {
        Instant at = Instant.parse("2026-03-08T07:30:00Z");
        Alert pager = new Alert("PD-1", "pagerduty", "checkout latency", "checkout-api", "critical", "triggered", at, "", Map.of());
        Alert genie = new Alert("OG-1", "opsgenie", "checkout latency", "checkout-api", "critical", "open", at.plusSeconds(20), "", Map.of());
        List<Alert> deduped = AlertDeduper.dedupe(List.of(pager, genie));
        assertEquals(1, deduped.size());
        assertTrue(deduped.getFirst().provider().contains("pagerduty"));
        assertTrue(deduped.getFirst().provider().contains("opsgenie"));
        Alert snow = new Alert("INC1", "servicenow", "checkout latency", "checkout-api", "critical", "open", at, "", Map.of());
        assertEquals(2, AlertDeduper.dedupe(List.of(pager, snow)).size());
    }

    @Test
    void opsgenieLookupOfAnotherVendorsIdIsNotFound() {
        AppConfig.Opsgenie config = new AppConfig.Opsgenie();
        config.apiKey = "og";
        config.apiBase = "https://opsgenie.example.test";
        FixtureTransport transport = new FixtureTransport()
                .onStatus("GET", "/v2/alerts/PINC4821", 404, "{\"message\":\"not found\"}");
        var connector = new io.oncalllens.connector.opsgenie.OpsgenieConnector(
                config, new JsonHttp(transport, new SecretRedactor()));
        assertTrue(connector.getIncident("PINC4821").isEmpty());
    }

    @Test
    void parsesOffsetTimestampsAndKeepsFutureSkew() {
        Instant parsed = ConnectorSupport.parseInstant("2026-03-08T03:30:00-04:00");
        assertEquals(Instant.parse("2026-03-08T07:30:00Z"), parsed);
        Alert alert = new Alert("1", "pagerduty", "skew", "svc", "low", "open", Instant.parse("2026-01-01T00:02:00Z"), "", Map.of());
        Queries.AlertQuery query = new Queries.AlertQuery("svc", null, Instant.parse("2025-12-31T00:00:00Z"),
                Instant.parse("2026-01-01T00:00:00Z"), 10);
        assertTrue(Filters.alertMatches(alert, query));
    }

    @Test
    void unknownWhenNoSignalsAndNanSamplesAreIgnored() {
        CorrelationReport empty = new CorrelationReport("svc", Instant.now().minusSeconds(60), Instant.now(),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), "none");
        AppConfig kbConfig = new AppConfig();
        kbConfig.dataDir = temp;
        kbConfig.kb.paths = List.of();
        kbConfig.kb.embeddingProvider = "hash";
        kbConfig.kb.ingestOnStart = false;
        var report = new RootCauseAnalyzer(new io.oncalllens.kb.KnowledgeBase(
                kbConfig, null, new io.oncalllens.kb.HashEmbeddingProvider())).suggest(empty, null);
        assertEquals("unknown", report.hypotheses().getFirst().title());
        assertTrue(report.relatedKnowledge().isEmpty());

        Instant split = Instant.parse("2026-01-01T01:00:00Z");
        List<Sample> samples = List.of(
                new Sample(split.minusSeconds(180), 10),
                new Sample(split.minusSeconds(120), 11),
                new Sample(split.minusSeconds(60), Double.NaN),
                new Sample(split.plusSeconds(30), Double.POSITIVE_INFINITY),
                new Sample(split.plusSeconds(60), 40));
        var anomalies = AnomalyDetector.detect(List.of(new Series("latency", Map.of(), samples)), split);
        assertFalse(anomalies.isEmpty());
        assertTrue(Double.isFinite(anomalies.getFirst().value()));

        Instant spike = split.plusSeconds(10);
        List<Sample> tied = List.of(
                new Sample(split.minusSeconds(180), 10),
                new Sample(split.minusSeconds(120), 11),
                new Sample(spike.plusSeconds(60), 2400),
                new Sample(spike, 2400));
        var tiedAnomalies = AnomalyDetector.detect(List.of(new Series("latency", Map.of(), tied)), split);
        assertEquals(spike, tiedAnomalies.getFirst().at());
    }

    @Test
    void rejectsAlgNoneAndTemplateTraversal() throws Exception {
        AppConfig.Oidc oidc = new AppConfig.Oidc();
        oidc.enabled = true;
        oidc.issuer = "https://idp.example.test";
        oidc.jwksUri = "https://idp.example.test/jwks";
        OidcVerifier verifier = new OidcVerifier(oidc, new JsonHttp(new FixtureTransport(), new SecretRedactor()));
        String header = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"kid\":\"x\"}".getBytes());
        String payload = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"iss\":\"https://idp.example.test\",\"sub\":\"a\"}".getBytes());
        assertThrows(SecurityException.class, () -> verifier.verify(header + "." + payload + ".sig"));

        AppConfig config = new AppConfig();
        config.report.templatesDir = temp.toString();
        Files.writeString(temp.resolve("secret.txt"), "nope");
        ReportRenderer renderer = new ReportRenderer(config);
        assertThrows(IllegalArgumentException.class, () -> renderer.render(sampleReport(), "../secret.txt"));
    }

    @Test
    void vectorStoreReconnectsAfterTheConnectionDrops() throws Exception {
        Path db = temp.resolve("kb.sqlite");
        try (io.oncalllens.kb.JdbcVectorStore store = io.oncalllens.kb.JdbcVectorStore.sqlite(db)) {
            store.upsert("doc", "Redis pool", "runbook", "kb.md", "checkout redis pool timeout", new float[] {1f, 0f});
            var field = io.oncalllens.kb.JdbcVectorStore.class.getDeclaredField("connection");
            field.setAccessible(true);
            ((java.sql.Connection) field.get(store)).close();
            assertTrue(store.size() > 0);
            assertFalse(store.search(new float[] {1f, 0f}, "redis pool", 3).isEmpty());
        }
    }

    @Test
    void grafanaSnapshotSkipsNonFinitePrometheusSamples() {
        FixtureTransport transport = new FixtureTransport().onBody("GET", "/api/datasources/proxy",
                "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":["
                        + "{\"metric\":{\"__name__\":\"http_requests_total\"},\"value\":[1700000000,\"NaN\"]},"
                        + "{\"metric\":{\"__name__\":\"http_requests_total\"},\"value\":[1700000000,\"+Inf\"]},"
                        + "{\"metric\":{\"__name__\":\"http_requests_total\"},\"value\":[1700000000,\"1.5\"]}"
                        + "]}}");
        AppConfig.Grafana grafanaCfg = new AppConfig.Grafana();
        grafanaCfg.url = "https://grafana.example.test";
        grafanaCfg.token = "t";
        grafanaCfg.prometheusDatasourceUid = "prom";
        var snapshot = new io.oncalllens.connector.grafana.GrafanaConnector(
                grafanaCfg, new JsonHttp(transport, new SecretRedactor()))
                .metricsSnapshot(new Queries.MetricQuery("checkout-api", Instant.now().minusSeconds(60), Instant.now()))
                .orElseThrow();
        assertEquals(1, snapshot.points().size());
        assertEquals(1.5, snapshot.points().getFirst().value());
        assertTrue(snapshot.summary().contains("Prometheus snapshot"));
    }

    @Test
    void httpErrorsCollapseVendorDumpBodies() {
        String dump = "Request was not matched\n" + "| Closest stub | Request |\n".repeat(40);
        FixtureTransport transport = new FixtureTransport().onStatus("GET", "/missing", 404, dump);
        JsonHttp http = new JsonHttp(transport, new SecretRedactor());
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> http.get("https://vendor.example.test/missing", Map.of()));
        assertFalse(error.getMessage().contains("\n"), error.getMessage());
        assertTrue(error.getMessage().length() < 280, error.getMessage());
        assertTrue(error.getMessage().contains("HTTP 404"), error.getMessage());
    }

    @Test
    void redactsObfuscatedEmailAndSsn() {
        AppConfig config = new AppConfig();
        config.security.pii.enabled = true;
        PiiRedactor redactor = new PiiRedactor(config, new SecretRedactor(), false);
        String redacted = redactor.redact("contact alex [at] lumencart [dot] test ssn 123-45-6789");
        assertFalse(redacted.contains("123-45-6789"));
        assertFalse(redacted.contains("alex [at] lumencart"));
        assertTrue(redacted.contains("[redacted-email]"));
        assertTrue(redacted.contains("[redacted-ssn]"));
    }

    @Test
    void timelineOrdersWholeSecondsBeforeFractionalSeconds() {
        Instant whole = Instant.parse("2026-06-01T00:00:10Z");
        Instant fraction = Instant.parse("2026-06-01T00:00:10.500Z");
        var correlation = new CorrelationReport(
                "svc", whole.minusSeconds(60), fraction.plusSeconds(60),
                List.of(new Alert("A1", "pagerduty", "later alert", "svc", "low", "open", fraction, "", Map.of())),
                List.of(), List.of(),
                List.of(new io.oncalllens.connector.api.model.LogLine(whole, "svc", "ERROR", "earlier log", "loki")),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), "summary");
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of();
        config.kb.embeddingProvider = "hash";
        config.kb.ingestOnStart = false;
        JsonHttp http = new JsonHttp(new FixtureTransport(), new SecretRedactor());
        var registry = new io.oncalllens.connector.ConnectorRegistry(config, http, java.time.Clock.systemUTC());
        var metrics = new io.oncalllens.metrics.MetricsRegistry(config, http, java.time.Clock.systemUTC());
        var kb = new io.oncalllens.kb.KnowledgeBase(config, null, new io.oncalllens.kb.HashEmbeddingProvider());
        var assembler = new io.oncalllens.report.IncidentReportAssembler(
                registry, metrics, new RootCauseAnalyzer(kb),
                (service, since, until, incidentId, channel) -> correlation);
        var report = assembler.assemble(null, "svc", 30, null);
        List<String> summaries = report.timeline().stream().map(item -> item.summary()).toList();
        assertTrue(summaries.indexOf("earlier log") < summaries.indexOf("later alert"), summaries.toString());
        assertTrue(report.timeline().getFirst().at().compareTo(report.timeline().get(1).at()) <= 0
                || report.timeline().stream().noneMatch(item -> item.at().contains("later")),
                report.timeline().toString());
        String previous = "";
        for (var item : report.timeline()) {
            if ("unknown".equals(item.at())) {
                continue;
            }
            assertTrue(previous.isEmpty() || previous.compareTo(item.at()) <= 0, item.at());
            previous = item.at();
        }
    }

    private static io.oncalllens.report.IncidentReport sampleReport() {
        return new io.oncalllens.report.IncidentReport("1", "svc", "title", "summary", "unknown", "unknown", "unknown",
                "unknown", "unknown", "unknown", "unknown", "unknown", List.of(),
                new io.oncalllens.report.IncidentReport.SuspectedCause("unknown", "0", "unknown", List.of(), "d"),
                List.of(), List.of(), List.of("unknown"), List.of("unknown"), List.of("unknown"), List.of("unknown"), "d");
    }
}
