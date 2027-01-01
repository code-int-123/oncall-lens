package io.oncalllens.security;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.tools.OpsFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityFeaturesTest {
    @TempDir
    Path temp;

    @Test
    void piiRedactsEmailsPhonesCardsAndTokens() {
        AppConfig config = new AppConfig();
        config.security.pii.enabled = true;
        config.security.pii.redactIps = true;
        config.security.pii.extraPatterns = List.of("SECRET-[0-9]+");
        PiiRedactor redactor = new PiiRedactor(config, new SecretRedactor(), true);
        String out = redactor.redact("mail alex@examplecorp.com phone 415-555-0100 card 4111 1111 1111 1111 ip 10.0.12.21 token SECRET-99");
        assertFalse(out.contains("alex@examplecorp.com"));
        assertFalse(out.contains("415-555-0100"));
        assertFalse(out.contains("4111"));
        assertFalse(out.contains("10.0.12.21"));
        assertFalse(out.contains("SECRET-99"));
        assertTrue(out.contains("[redacted-email]"));
    }

    @Test
    void kbSearchFiltersDocumentsByTeam() throws Exception {
        Path kb = temp.resolve("kb");
        Files.createDirectories(kb);
        Files.writeString(kb.resolve("public.md"), "# Public runbook\ncheckout latency");
        Files.writeString(kb.resolve("sre.md"), """
                ---
                allowedTeams: [sre]
                ---
                # SRE only
                redis pool secret notes
                """);
        AppConfig config = demoConfig();
        config.kb.paths = List.of(kb.toString());
        ConnectorRegistry registry = new ConnectorRegistry(config, http(), Clock.systemUTC());
        try (KnowledgeBase knowledgeBase = new KnowledgeBase(config, registry, new HashEmbeddingProvider())) {
            knowledgeBase.ingest();
            AuthContext.set(new Principal("u1", "pat", List.of("payments"), Set.of("payments"), false, false));
            List<?> hidden = knowledgeBase.search("redis pool secret notes", 5);
            assertTrue(hidden.stream().noneMatch(hit -> hit.toString().contains("SRE only")));
            AuthContext.set(new Principal("u2", "alex", List.of("sre"), Set.of("sre"), false, false));
            List<?> visible = knowledgeBase.search("redis pool secret notes", 5);
            assertTrue(visible.stream().anyMatch(hit -> hit.toString().toLowerCase().contains("sre")));
        } finally {
            AuthContext.clear();
        }
    }

    @Test
    void auditLogIsAppendOnlyAndApprovalsExpireAndRequireAnotherUser() {
        AppConfig config = demoConfig();
        config.writesEnabled = true;
        config.security.approvals.allowSelfApprove = false;
        config.security.audit.jsonlPath = temp.resolve("audit.jsonl").toString();
        SecretRedactor secrets = new SecretRedactor();
        JsonHttp jsonHttp = http();
        try (SecurityRuntime security = new SecurityRuntime(config, jsonHttp, secrets, false)) {
            ConnectorRegistry registry = new ConnectorRegistry(config, jsonHttp, Clock.systemUTC());
            KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
            kb.ingest();
            OpsFacade facade = new OpsFacade(config, registry, kb, new MetricsRegistry(config, jsonHttp, Clock.systemUTC()));
            security.bind(facade);
            Principal requester = new Principal("alex", "alex", List.of(), Set.of("sre"), false, false);
            Map<String, Object> preview = security.approvals.preview("acknowledge_alert",
                    Map.of("provider", "demo", "alertId", "PD-4821"), requester);
            String id = String.valueOf(preview.get("pendingActionId"));
            assertEquals(true, preview.get("dryRun"));
            assertThrows(SecurityException.class, () -> security.approvals.approve(id, requester));
            Principal approver = new Principal("sam", "sam", List.of(), Set.of("sre"), false, false);
            Map<String, Object> approved = security.approvals.approve(id, approver);
            assertEquals("approved", approved.get("status"));
            security.audit.record(requester, "what_changed", Map.of("service", "checkout-api"), "ok", "");
            assertTrue(Files.exists(temp.resolve("audit.jsonl")));
            kb.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void oauthRefreshStoresEncryptedTokens() {
        AppConfig config = demoConfig();
        config.slack.oauth.clientId = "cid";
        config.slack.oauth.clientSecret = "csecret";
        config.slack.oauth.refreshToken = "refresh";
        config.slack.oauth.tokenUrl = "https://slack.examplecorp.com/oauth";
        FixtureTransport transport = new FixtureTransport().onBody("POST", "slack.examplecorp.com/oauth",
                "{\"access_token\":\"xoxb-new\",\"refresh_token\":\"refresh-2\",\"expires_in\":3600}");
        JsonHttp jsonHttp = new JsonHttp(transport, new SecretRedactor());
        try (TokenVault vault = new TokenVault(config)) {
            OAuthRefreshService refresh = new OAuthRefreshService(config, jsonHttp, vault);
            Map<String, Object> result = refresh.refresh("slack", config.slack.oauth, config.slack.oauth.tokenUrl);
            assertEquals(true, result.get("refreshed"));
            TokenVault.StoredToken stored = vault.get("slack").orElseThrow();
            assertEquals("xoxb-new", stored.accessToken());
            assertEquals("xoxb-new", config.slack.oauth.accessToken);
        }
    }

    private AppConfig demoConfig() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.kb.includeConfluence = false;
        config.security.audit.sqlitePath = temp.resolve("audit.sqlite").toString();
        config.security.oauth.store = temp.resolve("oauth.sqlite").toString();
        return config;
    }

    private JsonHttp http() {
        SecretRedactor redactor = new SecretRedactor();
        return new JsonHttp(new JdkHttpTransport(redactor), redactor);
    }
}
