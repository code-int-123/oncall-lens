package io.oncalllens;

import io.oncalllens.config.AppConfig;
import io.oncalllens.config.ConfigLoader;
import io.oncalllens.connector.AlertDeduper;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.JsonPath;
import io.oncalllens.json.Jsons;
import io.oncalllens.report.MustacheRenderer;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.SecretRedactor;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.StringLength;
import tools.jackson.databind.JsonNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PropertyAndFuzzTest {
    @Property
    void dedupeIsIdempotentAndNeverInventsAlerts(@ForAll @IntRange(min = 0, max = 30) int count) {
        List<Alert> alerts = new ArrayList<>();
        Instant at = Instant.parse("2026-01-01T00:00:00Z");
        for (int i = 0; i < count; i++) {
            String provider = i % 2 == 0 ? "pagerduty" : "opsgenie";
            alerts.add(new Alert("id-" + i, provider, "same title", "svc", "low", "open", at.plusSeconds(i), "", Map.of()));
        }
        List<Alert> once = AlertDeduper.dedupe(alerts);
        List<Alert> twice = AlertDeduper.dedupe(once);
        assertEquals(once.size(), twice.size());
        assertTrue(once.size() <= alerts.size());
        if (count > 0) {
            assertEquals(1, once.size());
        }
    }

    @Property
    void redactionNeverReturnsRawEmail(@ForAll @StringLength(min = 1, max = 12) String local,
                                       @ForAll @StringLength(min = 1, max = 8) String domain) {
        String safeLocal = local.replaceAll("[^A-Za-z0-9]", "a");
        String safeDomain = domain.replaceAll("[^A-Za-z]", "b");
        if (safeLocal.isBlank()) {
            safeLocal = "user";
        }
        if (safeDomain.length() < 2) {
            safeDomain = "ex";
        }
        String email = safeLocal + "@" + safeDomain + ".test";
        AppConfig config = new AppConfig();
        config.security.pii.enabled = true;
        String redacted = new PiiRedactor(config, new SecretRedactor(), true).redact("owner " + email);
        assertFalse(redacted.contains(email));
    }

    @Property
    void mustacheLeavesNoRawTagsForSimpleValues(@ForAll @StringLength(max = 40) String value) {
        String rendered = new MustacheRenderer().render("Hello {{name}}", Map.of("name", value));
        assertFalse(rendered.contains("{{"));
        assertTrue(rendered.startsWith("Hello "));
    }

    @Property
    void jsonPathNeverThrowsOnArbitraryPaths(@ForAll String path) {
        JsonNode root = Jsons.parse("{\"items\":[{\"id\":\"a\"},{\"id\":\"b\"}],\"n\":1}");
        JsonPath.readAll(root, path);
        JsonPath.text(root, path == null ? "$" : path);
    }

    @Property
    void parseInstantNeverThrows(@ForAll String value) {
        ConnectorSupport.parseInstant(value);
    }

    @Property(tries = 40)
    void timelineMergeKeepsChronologicalOrder(@ForAll @IntRange(min = 0, max = 12) int count) {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = Path.of(System.getProperty("java.io.tmpdir"), "oncall-lens-prop");
        config.kb.paths = List.of();
        config.kb.embeddingProvider = "hash";
        config.kb.ingestOnStart = false;
        JsonHttp http = new JsonHttp(new FixtureTransport(), new SecretRedactor());
        var registry = new io.oncalllens.connector.ConnectorRegistry(config, http, java.time.Clock.systemUTC());
        var metrics = new io.oncalllens.metrics.MetricsRegistry(config, http, java.time.Clock.systemUTC());
        var kb = new io.oncalllens.kb.KnowledgeBase(config, null, new io.oncalllens.kb.HashEmbeddingProvider());
        List<Alert> alerts = new ArrayList<>();
        List<io.oncalllens.connector.api.model.LogLine> logs = new ArrayList<>();
        Instant base = Instant.parse("2026-06-01T00:00:00Z");
        for (int i = count - 1; i >= 0; i--) {
            alerts.add(new Alert("A" + i, "pagerduty", "alert " + i, "svc", "low", "open", base.plusSeconds(i * 10L), "", Map.of()));
            logs.add(new io.oncalllens.connector.api.model.LogLine(base.plusSeconds(i * 10L + 1), "svc", "ERROR", "log " + i, "loki"));
        }
        var correlation = new io.oncalllens.model.Models.CorrelationReport(
                "svc", base, base.plusSeconds(600), alerts, List.of(), List.of(), logs, List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), "summary");
        var assembler = new io.oncalllens.report.IncidentReportAssembler(
                registry, metrics, new io.oncalllens.analysis.RootCauseAnalyzer(kb),
                (service, since, until, incidentId, channel) -> correlation);
        var report = assembler.assemble(null, "svc", 30, null);
        String previous = "";
        for (var item : report.timeline()) {
            if (item.at() == null || "unknown".equals(item.at())) {
                continue;
            }
            assertTrue(previous.isEmpty() || previous.compareTo(item.at()) <= 0, item.at());
            previous = item.at();
        }
        assertEquals(alerts.size() + logs.size(), report.timeline().size());
    }

    @Property(tries = 80)
    void pagerDutyWebhookPayloadsFailClosedOrReturnAlerts(@ForAll String payload) {
        String body = payload == null ? "" : payload;
        var transport = new FixtureTransport().onBody("GET", "/incidents", body);
        AppConfig.PagerDuty pager = new AppConfig.PagerDuty();
        pager.apiToken = "token";
        pager.apiBase = "https://pagerduty.example.test";
        var connector = new io.oncalllens.connector.pagerduty.PagerDutyConnector(
                pager, new JsonHttp(transport, new SecretRedactor()));
        try {
            var alerts = connector.listAlerts(new io.oncalllens.connector.api.Queries.AlertQuery(null, null, null, null, 20));
            for (Alert alert : alerts) {
                assertEquals("pagerduty", alert.provider());
            }
        } catch (RuntimeException ignored) {
            // malformed vendor payloads must fail closed
        }
    }

    @Property(tries = 25)
    void yamlConnectorConfigDoesNotCrashOnRandomText(@ForAll @StringLength(max = 80) String text) throws Exception {
        Path file = Files.createTempFile("connector", ".yaml");
        Files.writeString(file, "demo: true\nhttpConnectors:\n  - id: x\n    note: \"" + text.replace("\"", "") + "\"\n");
        try {
            ConfigLoader.load(file, true, new SecretRedactor());
        } catch (RuntimeException ignored) {
            // invalid connector config must fail closed with a runtime error, not a JVM crash
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
