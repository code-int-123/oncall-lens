package io.oncalllens;

import io.oncalllens.analysis.RootCauseAnalyzer;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.AlertPriority;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.slack.SlackConnector;
import io.oncalllens.http.HttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.DocumentLoader;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.model.Models.KbHit;
import io.oncalllens.report.ReportRenderer;
import io.oncalllens.security.AuditLog;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Scenario3RegressionTest {
    @TempDir
    Path temp;

    @Test
    void criticalAlertSortsAheadOfNoiseAndMaintenanceIsFlagged() {
        Alert noise = alert("n", "noise", "low", "triggered");
        Alert real = alert("r", "critical checkout", "high", "triggered");
        Alert maint = alert("m", "scheduled maintenance", "low", "triggered");
        List<Alert> active = AlertPriority.active(List.of(noise, maint, real));
        assertEquals("r", active.getFirst().id());
        assertEquals(1, AlertPriority.flagged(List.of(noise, maint, real)).size());
        assertFalse(AlertPriority.maintenanceOrSilenced(null));
        assertTrue(AlertPriority.active(null).isEmpty());
        assertTrue(AlertPriority.flagged(null).isEmpty());
        assertEquals(0, AlertPriority.active(List.of(alert("w", "warn", "warning", "triggered"))).isEmpty() ? 1 : 0);
        assertEquals("p2", AlertPriority.active(List.of(
                alert("low", "low", "low", "triggered"),
                alert("p2", "medium", "p2", "triggered"))).getFirst().id());
        assertEquals("blank", AlertPriority.active(List.of(
                new Alert("blank", "pagerduty", "blank sev", "checkout-api", null, "triggered",
                        Instant.parse("2026-12-01T00:00:00Z"), "", Map.of()),
                alert("low2", "low", "low", "triggered"))).getFirst().id());
    }

    @Test
    void newSignalPatternsNameTheOperationalCause() {
        AppConfig config = new AppConfig();
        config.kb.paths = List.of();
        config.dataDir = temp;
        KnowledgeBase kb = new KnowledgeBase(config, null, new io.oncalllens.kb.HashEmbeddingProvider(32));
        RootCauseAnalyzer analyzer = new RootCauseAnalyzer(kb);
        assertCause(analyzer, "retry storm amplified the timeout", "retry");
        assertCause(analyzer, "WAF regex rule push caused CPU", "regex");
        assertCause(analyzer, "routes removed and service unreachable", "route");
        assertCause(analyzer, "agent update crashloop", "agent");
        assertCause(analyzer, "storage subsystem restart", "storage");
        assertCause(analyzer, "certificate x509 expired", "certificate");
        kb.close();
    }

    private static void assertCause(RootCauseAnalyzer analyzer, String title, String needle) {
        CorrelationReport correlation = new CorrelationReport(
                "checkout-api", Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"),
                List.of(alert("A", title, "high", "triggered")),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), title);
        var report = analyzer.suggest(correlation, null);
        assertTrue(report.hypotheses().getFirst().title().toLowerCase().contains(needle)
                        || report.hypotheses().getFirst().rationale().toLowerCase().contains(needle),
                report.hypotheses().getFirst().title());
    }

    @Test
    void unrelatedDeployDoesNotOutrankPoolExhaustion() {
        AppConfig config = new AppConfig();
        config.kb.paths = List.of();
        config.dataDir = temp;
        KnowledgeBase kb = new KnowledgeBase(config, null, new io.oncalllens.kb.HashEmbeddingProvider(32));
        CorrelationReport correlation = new CorrelationReport(
                "checkout-api", Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"),
                List.of(alert("POOL1", "checkout redis connection pool exhausted", "high", "triggered")),
                List.of(), List.of(), List.of(), List.of(),
                List.of(new ChangeEvent("77", "github", "checkout-api", "github_deployment",
                        "docs typo deploy of checkout-api", Instant.parse("2026-12-01T00:10:00Z"), "dev")),
                List.of(), List.of(), List.of(), List.of(), "pool exhausted");
        var report = new RootCauseAnalyzer(kb).suggest(correlation, null);
        assertTrue(report.hypotheses().getFirst().title().toLowerCase().contains("pool"),
                report.hypotheses().getFirst().title());
        assertFalse(report.hypotheses().getFirst().title().toLowerCase().contains("regression"),
                report.hypotheses().getFirst().title());
        kb.close();
    }

    @Test
    void cascadeKeepsUpstreamAlertsAndDropsAnUnrelatedService() {
        Alert checkout = alert("C", "checkout slow burn latency", "high", "triggered");
        Alert payments = new Alert("P", "pagerduty", "payments upstream 503", "payments", "high", "triggered",
                Instant.parse("2026-12-01T00:00:00Z"), "", Map.of());
        Alert billing = new Alert("B", "pagerduty", "billing unique-beta-token errors", "billing", "high", "triggered",
                Instant.parse("2026-12-01T00:00:00Z"), "", Map.of());
        String signals = "checkout-api upstream inventory 503 retry storm";
        assertTrue(io.oncalllens.analysis.CorrelationService.relatedAlert(checkout, "checkout-api", List.of(), signals));
        assertTrue(io.oncalllens.analysis.CorrelationService.relatedAlert(payments, "checkout-api", List.of(), signals));
        assertFalse(io.oncalllens.analysis.CorrelationService.relatedAlert(billing, "checkout-api", List.of(), signals));
        assertEquals(Instant.parse("2026-12-31T10:00:00Z"),
                io.oncalllens.connector.ConnectorSupport.parseInstant("2026-12-31T18:00:00.000+0800"));
        assertTrue(io.oncalllens.analysis.CorrelationService.relatedAlert(billing, null, List.of(), signals));
        assertTrue(io.oncalllens.analysis.CorrelationService.relatedAlert(
                new Alert("T", "pagerduty", "checkout-api fanout", "edge", "high", "triggered",
                        Instant.parse("2026-12-01T00:00:00Z"), "", Map.of()),
                "checkout-api", List.of(), "latency"));
        var incident = new io.oncalllens.connector.api.model.Incident(
                "WAF1", "pagerduty", "edge CPU spike after WAF regex rule push", "edge-waf", "high", "triggered",
                Instant.parse("2026-12-01T00:00:00Z"), List.of(), List.of(), List.of(), "");
        assertTrue(io.oncalllens.analysis.CorrelationService.relatedAlert(
                new Alert("D", "pagerduty", "edge CPU spike after WAF regex rule push dependent", "payments", "high",
                        "triggered", Instant.parse("2026-12-01T00:00:00Z"), "", Map.of()),
                "edge-waf", List.of(incident), "cpu"));
        assertFalse(io.oncalllens.analysis.CorrelationService.relatedAlert(payments, "checkout-api", List.of(), "latency only"));
        var alpha = new io.oncalllens.connector.api.model.Incident(
                "PINC-A", "pagerduty", "svc-alpha unique-alpha-token latency", "svc-alpha", "high", "triggered",
                Instant.parse("2026-12-01T00:00:00Z"), List.of(), List.of(), List.of(), "");
        assertFalse(io.oncalllens.analysis.CorrelationService.relatedAlert(
                new Alert("PINC-B", "pagerduty", "svc-beta unique-beta-token errors", "svc-beta", "high", "triggered",
                        Instant.parse("2026-12-01T00:00:00Z"), "", Map.of()),
                "svc-alpha", List.of(alpha), "latency"));
    }

    @Test
    void matchingChangeStillExplainsTheSameCauseFamily() {
        AppConfig config = new AppConfig();
        config.kb.paths = List.of();
        config.dataDir = temp;
        KnowledgeBase kb = new KnowledgeBase(config, null, new io.oncalllens.kb.HashEmbeddingProvider(32));
        RootCauseAnalyzer analyzer = new RootCauseAnalyzer(kb);
        assertExplained(analyzer, "checkout redis connection pool exhausted", "reduced Redis pool maxTotal");
        assertExplained(analyzer, "certificate x509 expired", "rotated expired certificate");
        assertExplained(analyzer, "memory leak oomkill", "raised memory heap limit");
        assertExplained(analyzer, "payments upstream 503 retry storm", "dependency retry budget change");
        assertExplained(analyzer, "WAF regex rule push", "pushed WAF regex rule");
        assertExplained(analyzer, "routes removed and unreachable", "config push withdrew route");
        assertExplained(analyzer, "agent update crashloop", "fleet agent update");
        assertExplained(analyzer, "storage subsystem restart", "storage volume restart");
        assertNotExplained(analyzer, "certificate x509 expired", "docs typo deploy");
        assertNotExplained(analyzer, "memory leak oomkill", "docs typo deploy");
        assertNotExplained(analyzer, "payments upstream 503", "docs typo deploy");
        assertNotExplained(analyzer, "WAF regex rule push", "docs typo deploy");
        assertNotExplained(analyzer, "routes removed and unreachable", "docs typo deploy");
        assertNotExplained(analyzer, "agent update crashloop", "docs typo deploy");
        assertNotExplained(analyzer, "storage subsystem restart", "docs typo deploy");
        CorrelationReport otherService = new CorrelationReport(
                "checkout-api", Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"),
                List.of(alert("L", "checkout latency", "high", "triggered")),
                List.of(), List.of(), List.of(), List.of(),
                List.of(new ChangeEvent("9", "github", "billing", "deploy", "billing deploy",
                        Instant.parse("2026-12-01T00:10:00Z"), "dev")),
                List.of(), List.of(), List.of(), List.of(), "latency");
        var ranked = analyzer.suggest(otherService, null);
        assertFalse(ranked.hypotheses().isEmpty());
        assertFalse(ranked.hypotheses().getFirst().title().toLowerCase().contains("regression"),
                ranked.hypotheses().toString());
        kb.close();
    }

    private static void assertExplained(RootCauseAnalyzer analyzer, String alertTitle, String changeSummary) {
        var report = analyzer.suggest(correlation(alertTitle, changeSummary), null);
        assertTrue(report.hypotheses().stream().anyMatch(h -> h.title().toLowerCase().contains("regression")
                        || h.rationale().toLowerCase().contains(changeSummary.toLowerCase())),
                report.hypotheses().toString());
    }

    private static void assertNotExplained(RootCauseAnalyzer analyzer, String alertTitle, String changeSummary) {
        var report = analyzer.suggest(correlation(alertTitle, changeSummary), null);
        assertFalse(report.hypotheses().getFirst().title().toLowerCase().contains("regression"),
                report.hypotheses().getFirst().title());
    }

    private static CorrelationReport correlation(String alertTitle, String changeSummary) {
        return new CorrelationReport(
                "checkout-api", Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-01T01:00:00Z"),
                List.of(alert("A", alertTitle, "high", "triggered")),
                List.of(), List.of(), List.of(), List.of(),
                List.of(new ChangeEvent("77", "github", "checkout-api", "deploy", changeSummary,
                        Instant.parse("2026-12-01T00:10:00Z"), "dev")),
                List.of(), List.of(), List.of(), List.of(), alertTitle);
    }

    @Test
    void slackMarksEditedDeletedAndThreadMessages() {
        AppConfig.Slack config = new AppConfig.Slack();
        config.apiBase = "http://slack.test";
        config.botToken = "xoxb";
        JsonHttp http = new JsonHttp((method, url, headers, body) -> {
            if (url.contains("conversations.replies")) {
                return new HttpTransport.HttpResponse(200, """
                        {"ok":true,"messages":[
                          {"ts":"1700000000.000100","user":"U1","text":"parent"},
                          {"ts":"1700000001.000100","thread_ts":"1700000000.000100","user":"U2","text":"reply"}
                        ]}
                        """);
            }
            return new HttpTransport.HttpResponse(200, """
                    {"ok":true,"messages":[
                      {"ts":"1700000000.000100","user":"U1","text":"parent","reply_count":1},
                      {"ts":"1700000002.000100","user":"U1","text":"old","edited":{"user":"U1","ts":"1700000003.000100"}},
                      {"ts":"1700000004.000100","user":"U1","text":"gone","subtype":"message_deleted"}
                    ],"response_metadata":{"next_cursor":""}}
                    """);
        }, new SecretRedactor());
        var messages = new SlackConnector(config, http).channelHistory("C123", null, 10);
        String joined = messages.toString();
        assertTrue(joined.contains("[edited]"), joined);
        assertTrue(joined.contains("[deleted]"), joined);
        assertTrue(joined.contains("[thread]"), joined);
    }

    @Test
    void knowledgeRankingPrefersNewerConflictingRunbookAndExpandsLanguage() {
        assertTrue(KnowledgeBase.expandQuery("certificate").contains("证书"));
        assertTrue(KnowledgeBase.expandQuery("延迟").contains("latency"));
        var ranked = KnowledgeBase.rankKnowledge(List.of(
                new KbHit("old", "Old", "local", "/kb/2024-01-01-old.md", "restart the pool immediately", 0.80),
                new KbHit("new", "New", "local", "/kb/2026-06-01-new.md", "do not restart the pool", 0.78),
                new KbHit("dup", "Dup", "local", "/kb/dup.md", "restart the pool immediately", 0.70)
        ), 5);
        assertEquals("new", ranked.getFirst().documentId());
        assertTrue(ranked.getFirst().excerpt().contains("Conflict"));
        assertEquals(2, ranked.size());
    }

    @Test
    void emptyPdfAndUnreadablePdfDoNotAbortIngest() throws Exception {
        Path empty = temp.resolve("empty.pdf");
        Files.write(empty, minimalPdf(""));
        var loaded = new DocumentLoader().loadFile(empty);
        assertTrue(loaded.isPresent());
        assertTrue(loaded.get().text().contains("no extractable text"));
        Path bad = temp.resolve("bad.pdf");
        Files.writeString(bad, "not a pdf");
        var docs = new DocumentLoader().loadPaths(List.of(temp.toString()));
        assertFalse(docs.isEmpty());
    }

    @Test
    void longReportKeepsSuspectedCauseAndOpenQuestions() {
        String body = "intro\n" + "timeline line\n".repeat(2000)
                + "## Suspected root cause\n\npool exhaustion\n\n## Open questions\n\nconfirm pool\n\n## Sources\n\npagerduty\n";
        String kept = ReportRenderer.keepKeySections(body);
        assertTrue(kept.contains("Suspected root cause"));
        assertTrue(kept.contains("pool exhaustion"));
        assertTrue(kept.contains("Open questions"));
        assertTrue(kept.length() < body.length());
    }

    @Test
    void auditExportForgetAndPurgeKeepTheRowAndDropPersonalData() {
        AppConfig config = new AppConfig();
        config.dataDir = temp;
        config.security.audit.enabled = true;
        config.security.audit.sqlitePath = temp.resolve("audit.sqlite").toString();
        AuditLog audit = new AuditLog(config, new PiiRedactor(config, new SecretRedactor(), false));
        audit.record(null, "list_connectors", Map.of("user", "alex"), "ok", "alex opened the tool");
        assertFalse(audit.exportRows().isEmpty());
        assertTrue(audit.forgetUser("alex") >= 1);
        String exported = audit.exportRows().toString();
        assertTrue(exported.contains("[removed]"), exported);
        assertFalse(exported.contains("alex"), exported);
        audit.close();
    }

    @Test
    void approvedForgetAndPurgeRunThroughTheApprovalExecutor() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.writesEnabled = true;
        config.dataDir = temp;
        config.security.approvals.required = true;
        config.security.approvals.allowSelfApprove = true;
        config.security.audit.enabled = true;
        config.security.audit.sqlitePath = temp.resolve("audit.sqlite").toString();
        config.security.audit.retentionDays = 1;
        config.kb.paths = List.of();
        PiiRedactor pii = new PiiRedactor(config, new SecretRedactor(), false);
        try (AuditLog audit = new AuditLog(config, pii);
             io.oncalllens.security.ApprovalService approvals = new io.oncalllens.security.ApprovalService(config, audit);
             KnowledgeBase kb = new KnowledgeBase(config, null, new io.oncalllens.kb.HashEmbeddingProvider(32))) {
            approvals.setFacade(new io.oncalllens.tools.OpsFacade(config,
                    new io.oncalllens.connector.ConnectorRegistry(config, null, java.time.Clock.systemUTC()), kb));
            audit.record(null, "list_connectors", Map.of("user", "alex"), "ok", "alex opened the tool");
            var preview = approvals.preview("forget_user_data", Map.of("username", "alex"),
                    io.oncalllens.security.Principal.localUser());
            approvals.approve(String.valueOf(preview.get("pendingActionId")), io.oncalllens.security.Principal.localUser());
            assertFalse(audit.exportRows().toString().contains("alex"), audit.exportRows().toString());
            var purge = approvals.preview("purge_expired_audit", Map.of(), io.oncalllens.security.Principal.localUser());
            var approved = approvals.approve(String.valueOf(purge.get("pendingActionId")),
                    io.oncalllens.security.Principal.localUser());
            assertEquals("approved", approved.get("status"));
        }
    }

    private static Alert alert(String id, String title, String severity, String status) {
        return new Alert(id, "pagerduty", title, "checkout-api", severity, status,
                Instant.parse("2026-12-01T00:00:00Z"), "", Map.of());
    }

    private static byte[] minimalPdf(String text) {
        String stream = "BT /F1 12 Tf 10 100 Td (" + text + ") Tj ET";
        String pdf = """
                %%PDF-1.1
                1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj
                2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj
                3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >> endobj
                4 0 obj << /Length %d >> stream
                %s
                endstream endobj
                5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj
                trailer << /Root 1 0 R >>
                %%%%EOF
                """.formatted(stream.length(), stream);
        return pdf.getBytes(StandardCharsets.US_ASCII);
    }
}
