package io.oncalllens;

import io.oncalllens.bot.IncidentBot;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.AlertDeduper;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.memory.IncidentMemoryService;
import io.oncalllens.metrics.AnomalyDetector;
import io.oncalllens.metrics.MetricsModels.Sample;
import io.oncalllens.metrics.MetricsModels.Series;
import io.oncalllens.report.MustacheRenderer;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.topology.TopologyModels.Edge;
import io.oncalllens.topology.TopologyService;
import io.oncalllens.webhook.WebhookEvent;
import io.oncalllens.webhook.WebhookInbox;
import io.oncalllens.webhook.WebhookParser;
import io.oncalllens.webhook.WebhookVerifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Scenario7RegressionTest {
    private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

    @TempDir
    Path temp;

    // ---- metrics ----

    @Test
    void flatZeroSeriesIsNotAnAnomaly() {
        assertTrue(detect(0, 0, 0, 0).isEmpty());
    }

    @Test
    void riseFromZeroAndDropToZeroAreStillAnomalies() {
        assertEquals(1, detect(0, 0, 0, 5).size());
        assertEquals(1, detect(100, 100, 100, 0).size());
    }

    private static List<?> detect(double a, double b, double c, double incident) {
        List<Sample> samples = List.of(new Sample(T0.minusSeconds(180), a), new Sample(T0.minusSeconds(120), b),
                new Sample(T0.minusSeconds(60), c), new Sample(T0.plusSeconds(60), incident));
        return AnomalyDetector.detect(List.of(new Series("errors", Map.of(), samples)), T0);
    }

    // ---- alert dedup ----

    @Test
    void differentNonLatinTitlesAreNotDuplicates() {
        assertEquals(2, AlertDeduper.dedupe(List.of(
                alert("1", "pagerduty", "数据库连接池耗尽"), alert("2", "opsgenie", "支付证书过期"))).size());
    }

    @Test
    void sameNonLatinTitleIsStillDeduplicated() {
        assertEquals(1, AlertDeduper.dedupe(List.of(
                alert("1", "pagerduty", "数据库连接池耗尽!"), alert("2", "opsgenie", "数据库连接池耗尽"))).size());
    }

    @Test
    void tenThousandDistinctAlertsDedupeQuickly() {
        List<Alert> storm = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            storm.add(alert("BULK-" + i, "pagerduty", "bulk alert " + i));
        }
        storm.add(alert("again", "opsgenie", "Bulk alert 9999"));
        assertEquals(10_000, assertTimeout(Duration.ofSeconds(5), () -> AlertDeduper.dedupe(storm)).size());
    }

    private static Alert alert(String id, String provider, String title) {
        return new Alert(id, provider, title, "checkout-api", "critical", "triggered", T0, "", Map.of());
    }

    // ---- webhooks ----

    @Test
    void opsgenieCloseIsStoredAndResolvesTheAlert() {
        String create = """
                {"action":"Create","alert":{"alertId":"OG-1","message":"cpu","createdAt":1796119200000,"updatedAt":1796119200000000000}}
                """;
        String close = """
                {"action":"Close","alert":{"alertId":"OG-1","message":"cpu","createdAt":1796119200000,"updatedAt":1796119500000000000}}
                """;
        try (WebhookInbox inbox = new WebhookInbox(config())) {
            assertEquals(List.of(true), store(inbox, "opsgenie", create));
            assertEquals(List.of(true), store(inbox, "opsgenie", close));
            assertEquals(List.of(false), store(inbox, "opsgenie", close), "a retried delivery stays idempotent");
            WebhookEvent latest = inbox.ordered("OG-1").getLast();
            assertEquals("Close", latest.status());
            assertTrue(latest.resolved());
            assertEquals(Instant.ofEpochMilli(1796119500000L), latest.occurredAt());
        }
    }

    @Test
    void resolveSortsAfterTriggerWhenTimestampsTie() {
        try (WebhookInbox inbox = new WebhookInbox(config())) {
            store(inbox, "opsgenie", "{\"action\":\"Close\",\"alert\":{\"alertId\":\"OG-2\",\"createdAt\":1796119200000}}");
            store(inbox, "opsgenie", "{\"action\":\"Create\",\"alert\":{\"alertId\":\"OG-2\",\"createdAt\":1796119200000}}");
            assertEquals("Close", inbox.latestStatus("OG-2"));
        }
    }

    @Test
    void alertmanagerRefireAfterResolveStartsANewGeneration() {
        String first = am("firing", "2026-12-01T10:00:00Z", "0001-01-01T00:00:00Z");
        try (WebhookInbox inbox = new WebhookInbox(config())) {
            assertEquals(List.of(true), store(inbox, "alertmanager", first));
            assertEquals(List.of(false), store(inbox, "alertmanager", first), "repeat_interval resend is a duplicate");
            store(inbox, "alertmanager", am("resolved", "2026-12-01T10:00:00Z", "2026-12-01T10:20:00Z"));
            assertEquals(Instant.parse("2026-12-01T10:20:00Z"), inbox.ordered("fp-1").getLast().occurredAt());
            assertEquals(List.of(true), store(inbox, "alertmanager",
                    am("firing", "2026-12-01T11:00:00Z", "0001-01-01T00:00:00Z")));
            assertEquals(2, inbox.triggerGenerations("fp-1"));
            assertEquals("firing", inbox.latestStatus("fp-1"));
        }
    }

    private static String am(String status, String startsAt, String endsAt) {
        return "{\"alerts\":[{\"fingerprint\":\"fp-1\",\"status\":\"" + status
                + "\",\"labels\":{\"alertname\":\"Latency\",\"service\":\"checkout-api\"},\"startsAt\":\"" + startsAt
                + "\",\"endsAt\":\"" + endsAt + "\"}]}";
    }

    @Test
    void datadogRecoveryResolvesTheTriggeredMonitor() {
        WebhookEvent triggered = WebhookParser.parse("datadog",
                "{\"id\":\"ev-1\",\"alert_id\":\"99\",\"alert_transition\":\"Triggered\"}").getFirst();
        WebhookEvent recovered = WebhookParser.parse("datadog",
                "{\"id\":\"ev-2\",\"alert_id\":\"99\",\"alert_transition\":\"Recovered\"}").getFirst();
        assertEquals("99", triggered.incidentId());
        assertEquals(triggered.incidentId(), recovered.incidentId());
        assertNotEquals(triggered.deliveryId(), recovered.deliveryId());
        assertTrue(recovered.resolved());
        assertFalse(recovered.triggered());
    }

    @Test
    void anyRotatedSignatureIsAccepted() {
        String body = "{\"event\":{}}";
        String good = "v1=" + WebhookVerifier.hmacHex("new-secret", body);
        String old = "v1=" + WebhookVerifier.hmacHex("old-secret", body);
        assertTrue(WebhookVerifier.verify("new-secret", body, Map.of("X-PagerDuty-Signature", old + "," + good), false));
        assertTrue(WebhookVerifier.verify("new-secret", body, Map.of("X-PagerDuty-Signature", good + ", " + old), false));
        assertFalse(WebhookVerifier.verify("new-secret", body, Map.of("X-PagerDuty-Signature", old + "," + old), false));
        assertFalse(WebhookVerifier.verify("new-secret", body, Map.of("X-PagerDuty-Signature", ","), false));
    }

    @Test
    void investigationJsonStaysValidForMultilineAndBracketedText() {
        try (WebhookInbox inbox = new WebhookInbox(config())) {
            String report = "line one\nline \"two\"\tend";
            inbox.saveInvestigation("a", "INC-1", "checkout\napi", "complete", "webhook", report, "[deleted] note");
            var node = Jsons.parse(inbox.investigationJson("INC-1"));
            assertEquals(report, Jsons.text(node, "report"));
            assertEquals("[deleted] note", Jsons.text(node, "audit"));
            assertEquals("checkout\napi", Jsons.text(node, "service"));
            inbox.saveInvestigation("b", "INC-2", "api", "complete", "webhook", "{\"body\":\"x\"}", "[]");
            assertEquals("x", Jsons.text(Jsons.parse(inbox.investigationJson("INC-2")).get("report"), "body"));
        }
    }

    private static List<Boolean> store(WebhookInbox inbox, String source, String body) {
        List<Boolean> inserted = new ArrayList<>();
        WebhookParser.parse(source, body).forEach(event -> inserted.add(inbox.insert(event)));
        return inserted;
    }

    // ---- redaction ----

    @Test
    void basicAuthorizationCredentialsAreRedacted() {
        String out = new SecretRedactor().redact("Authorization: Basic dXNlcjpodW50ZXIy next");
        assertFalse(out.contains("dXNlcjpodW50ZXIy"), out);
        assertTrue(out.endsWith(" next"), out);
    }

    @Test
    void jsonSecretsAreRedactedAndTheJsonStaysValid() {
        SecretRedactor redactor = new SecretRedactor();
        String out = redactor.redact(Jsons.stringify(Map.of("password", "hunter2, \"really\"")));
        assertEquals("***", Jsons.text(Jsons.parse(out), "password"));
        // A JSON log line carried inside another JSON document has escaped quotes.
        String nested = redactor.redact(Jsons.stringify(Map.of("message", "{\"api_key\":\"abc123\",\"ok\":1}")));
        assertFalse(nested.contains("abc123"), nested);
        assertTrue(Jsons.text(Jsons.parse(nested), "message").contains("\"ok\":1"), nested);
        String inline = redactor.redact(Jsons.stringify(Map.of("message", "login password=hunter2")));
        assertEquals("login password=***", Jsons.text(Jsons.parse(inline), "message"));
    }

    @Test
    void quotedKeyValueSecretsAreRedacted() {
        String out = new SecretRedactor().redact("password=\"$ecret1\" secret=ab\"cd next");
        assertFalse(out.contains("ecret1"), out);
        assertFalse(out.contains("cd"), out);
        assertTrue(out.endsWith(" next"), out);
    }

    @Test
    void veryLongSecretValuesDoNotOverflowTheStack() {
        SecretRedactor redactor = new SecretRedactor();
        for (String value : List.of("a".repeat(200_000), "\\n".repeat(100_000))) {
            assertEquals("secret=***", redactor.redact("secret=" + value));
            assertEquals("\"secret\":\"***\"", redactor.redact("\"secret\":\"" + value + "\""));
            assertEquals("\\\"secret\\\":\\\"***\\\"", redactor.redact("\\\"secret\\\":\\\"" + value + "\\\""));
        }
    }

    @Test
    void longerSecretIsRedactedWhenAShorterOneIsItsPrefix() {
        SecretRedactor redactor = new SecretRedactor();
        redactor.remember("lumen-key");
        redactor.remember("lumen-key-production");
        assertEquals("using ***", redactor.redact("using lumen-key-production"));
    }

    // ---- templates ----

    @Test
    void mustacheSectionsAcceptInnerWhitespace() {
        MustacheRenderer renderer = new MustacheRenderer();
        assertEquals("[a][b]!", renderer.render("{{# items }}[{{ . }}]{{/ items }}!", Map.of("items", List.of("a", "b"))));
        assertEquals("none!", renderer.render("{{^ items }}none{{/items}}!", Map.of("items", List.of())));
    }

    @Test
    void unclosedMustacheSectionDoesNotCrash() {
        assertEquals("a b", new MustacheRenderer().render("a {{#on}}b", Map.of("on", true)));
    }

    // ---- bot ----

    @Test
    void slackOkFalseIsNotReportedAsPosted() {
        Map<String, Object> out = bot(botConfig(), new FixtureTransport()
                .onBody("POST", "/api/chat.postMessage", "{\"ok\":false,\"error\":\"channel_not_found\"}"))
                .onIncident("INC-1", "checkout-api", "latency", "triggered", "draft");
        assertEquals(Boolean.FALSE, out.get("posted"));
        assertTrue(String.valueOf(out.get("error")).contains("channel_not_found"));
    }

    @Test
    void slackFailureDoesNotStopTheTeamsPost() {
        AppConfig config = botConfig();
        config.bot.teamsApiBase = "http://teams.test";
        IncidentBot bot = bot(config, new FixtureTransport()
                .onBody("POST", "/api/chat.postMessage", "{\"ok\":false,\"error\":\"channel_not_found\"}")
                .onBody("POST", "/messages", "{\"id\":\"m-1\"}"));
        for (Map<String, Object> out : List.of(
                bot.onIncident("INC-1", "checkout-api", "latency", "triggered", "draft"),
                bot.reply("INC-1", "", "", "answer"))) {
            assertEquals(Boolean.TRUE, out.get("posted"));
            assertTrue(out.containsKey("teams"));
            assertFalse(out.containsKey("slack"));
            assertTrue(String.valueOf(out.get("error")).contains("channel_not_found"));
        }
    }

    private AppConfig botConfig() {
        AppConfig config = config();
        config.writesEnabled = true;
        config.bot.enabled = true;
        config.bot.createChannels = false;
        config.bot.slackApiBase = "http://slack.test";
        return config;
    }

    private static IncidentBot bot(AppConfig config, FixtureTransport transport) {
        return new IncidentBot(config, new JsonHttp(transport, new SecretRedactor()), null, null, null);
    }

    // ---- topology ----

    @Test
    void ingressKeepsEveryBackendFromTheLatestObservation() {
        try (TopologyService topology = new TopologyService(config(), null, null)) {
            topology.record(new Edge("edge", "retired-api", "ingress", "kubernetes", T0.minusSeconds(600)));
            topology.record(new Edge("edge", "checkout-api", "ingress", "kubernetes", T0));
            topology.record(new Edge("edge", "payments-api", "ingress", "kubernetes", T0));
            List<String> downstream = topology.downstream("edge", T0);
            assertTrue(downstream.containsAll(List.of("checkout-api", "payments-api")), downstream.toString());
            assertFalse(downstream.contains("retired-api"));
        }
    }

    // ---- incident memory ----

    @Test
    void webhookResolvedIncidentsOnOneServiceAreAllRemembered() {
        try (IncidentMemoryService memory = new IncidentMemoryService(config(), null, null)) {
            assertEquals(true, memory.index("INC-1", "checkout-api", "Resolved from webhook", List.of()).get("indexed"));
            assertEquals(true, memory.index("INC-2", "checkout-api", "Resolved from webhook", List.of()).get("indexed"));
            assertEquals(true, memory.index("INC-3", "checkout-api", "Raised the pool size", List.of()).get("indexed"));
            assertEquals("INC-3", memory.index("INC-4", "checkout-api", "Raised the pool size", List.of()).get("duplicateOf"));
        }
    }

    private AppConfig config() {
        AppConfig config = new AppConfig();
        config.dataDir = temp;
        config.topology.store = temp.resolve("topology.sqlite").toString();
        config.memory.store = temp.resolve("incidents.sqlite").toString();
        return config;
    }
}
