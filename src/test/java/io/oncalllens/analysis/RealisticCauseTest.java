package io.oncalllens.analysis;

import io.oncalllens.benchmark.BenchmarkRunner;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.model.Models.Hypothesis;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealisticCauseTest {
    private static final Instant AT = Instant.parse("2026-12-01T00:10:00Z");

    @TempDir
    Path temp;

    @Test
    void developmentCasesAreAllNamed() throws Exception {
        Map<String, Object> result = BenchmarkRunner.run(Path.of("benchmark/realistic-dev.json"), temp);
        assertEquals(result.get("cases"), result.get("named"), String.valueOf(result.get("rows")));
    }

    /** A floor, not a target: do not tune rules against the holdout. See docs/benchmark.md. */
    @Test
    void holdoutDoesNotRegress() throws Exception {
        Map<String, Object> result = BenchmarkRunner.run(Path.of("benchmark/realistic-holdout.json"), temp);
        assertEquals(49, result.get("cases"));
        assertTrue((int) result.get("named") >= 47, String.valueOf(result.get("rows")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "dial tcp: lookup payments.svc.cluster.local: no such host | DNS resolution failure",
            "[gc] Pause Full (G1 Compaction Pause) 4012M->3990M(4096M) 6213.4ms | JVM GC pauses",
            "heartbeat failed since group is rebalancing; records-lag-max=184223 | Kafka consumer lag or rebalance storm",
            "ERROR: canceling statement due to lock timeout | Postgres lock contention or deadlock",
            "RESOURCE_EXHAUSTED: You have exceeded your vCPU limit in this region | Cloud quota or limit hit"})
    void vendorMessagesNameTheCause(String log, String cause) {
        assertEquals(cause, top(List.of(), "error", log).title());
    }

    @Test
    void evidenceCitesTheLineThatNamedTheCause() {
        Hypothesis top = top(List.of(), "error", "HTTP 503 from payments", "lookup payments: no such host");
        assertEquals("DNS resolution failure", top.title());
        assertEquals("lookup payments: no such host", top.evidence().getFirst().summary());
    }

    @Test
    void countsInTheSummaryAreNotStatusCodes() {
        CorrelationReport report = report(List.of(), "info", "Correlation for items-api: 503 log lines", "heartbeat ok");
        assertEquals("unknown", suggest(report).getFirst().title());
    }

    @Test
    void successOnlyHidesALineWithoutAFailure() {
        assertTrue(CauseSignatures.healthy("certificate renewed"));
        assertFalse(CauseSignatures.healthy("certificate renewed but reload failed"));
        assertEquals("Certificate expiry", top(List.of(), "error", "certificate loaded, x509 handshake failure").title());
    }

    @Test
    void onlyARelatedChangeExplainsTheCause() {
        String log = "FATAL: could not write: No space left on device";
        List<Hypothesis> unrelated = suggest(report(List.of(change("fix button colour")), "error", "", log));
        List<Hypothesis> related = suggest(report(List.of(change("halve the data volume size")), "error", "", log));
        assertEquals("Disk full on a node", unrelated.getFirst().title());
        assertEquals("Disk full on a node", related.getFirst().title());
        assertFalse(unrelated.stream().anyMatch(item -> item.title().startsWith("Regression")));
        assertTrue(related.stream().anyMatch(item -> item.title().startsWith("Regression")));
    }

    @Test
    void veryLongLinesAreMatchedQuickly() {
        String[] lines = {"replica ".repeat(1_000), "bgp ".repeat(2_000), "throttl cp ".repeat(700), "gc 12 ".repeat(1_300),
                "server ".repeat(1_100), "exceeded the ".repeat(600)};
        assertTimeout(Duration.ofSeconds(5), () -> CauseSignatures.cause(Arrays.asList(lines)));
        assertTimeout(Duration.ofSeconds(5), () -> CauseSignatures.symptom(Arrays.asList(lines)));
    }

    private Hypothesis top(List<ChangeEvent> changes, String level, String... logs) {
        return suggest(report(changes, level, "", logs)).getFirst();
    }

    private List<Hypothesis> suggest(CorrelationReport report) {
        AppConfig config = new AppConfig();
        config.dataDir = temp;
        config.kb.paths = List.of();
        config.kb.store = temp.resolve("kb.sqlite").toString();
        try (KnowledgeBase kb = new KnowledgeBase(config, null, new HashEmbeddingProvider(32))) {
            return new RootCauseAnalyzer(kb).suggest(report, "").hypotheses();
        }
    }

    private static ChangeEvent change(String summary) {
        return new ChangeEvent("chg-1", "github", "items-api", "deploy", summary, AT.minusSeconds(60), "alex");
    }

    private static CorrelationReport report(List<ChangeEvent> changes, String level, String summary, String... logs) {
        return new CorrelationReport("items-api", AT.minusSeconds(600), AT.plusSeconds(600),
                List.of(new Alert("a-1", "pagerduty", "items-api page", "items-api", "high", "triggered", AT, "", Map.of())),
                List.of(), List.of(),
                Arrays.stream(logs).map(log -> new LogLine(AT, "items-api", level, log, "loki")).toList(),
                List.of(), changes, List.of(), List.of(), List.of(), List.of(), summary);
    }
}
