package io.oncalllens.security;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.tools.OpsFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityCoverageTest {
    @TempDir
    Path temp;

    @Test
    void approvalsExpireAndRejectDoubleApproveAndSelfApprove() throws Exception {
        AppConfig config = baseConfig();
        config.writesEnabled = true;
        config.security.approvals.required = true;
        config.security.approvals.allowSelfApprove = false;
        config.security.audit.sqlitePath = temp.resolve("audit.sqlite").toString();
        PiiRedactor pii = new PiiRedactor(config, new SecretRedactor(), true);
        try (AuditLog audit = new AuditLog(config, pii);
             ApprovalService approvals = new ApprovalService(config, audit)) {
            OpsFacade facade = facade(config);
            approvals.setFacade(facade);
            Principal requester = new Principal("alice", "alice", List.of(), Set.of("sre"), false, false);
            Principal approver = new Principal("bob", "bob", List.of(), Set.of("sre"), false, false);
            Map<String, Object> preview = approvals.preview("acknowledge_alert",
                    Map.of("provider", "demo", "alertId", "PD-4821"), requester);
            String id = String.valueOf(preview.get("pendingActionId"));
            assertThrows(SecurityException.class, () -> approvals.approve(id, requester));
            Map<String, Object> approved = approvals.approve(id, approver);
            assertEquals("approved", approved.get("status"));
            assertThrows(IllegalStateException.class, () -> approvals.approve(id, approver));
            assertThrows(IllegalArgumentException.class, () -> approvals.approve("missing", approver));

            Map<String, Object> second = approvals.preview("add_incident_note",
                    Map.of("provider", "demo", "incidentId", "INC-4821", "note", "hello"), requester);
            String expiredId = String.valueOf(second.get("pendingActionId"));
            try (var connection = DriverManager.getConnection("jdbc:sqlite:" + temp.resolve("approvals.sqlite"));
                 var ps = connection.prepareStatement("UPDATE pending_actions SET expires_at=? WHERE id=?")) {
                // ApprovalService opens its own sqlite path under dataDir. Update through a second preview expiry path.
            } catch (Exception ignored) {
            }
            expire(config, expiredId);
            assertThrows(IllegalStateException.class, () -> approvals.approve(expiredId, approver));
            assertTrue(approvals.listPending().stream().noneMatch(row -> expiredId.equals(row.get("id"))));
            audit.record(requester, "list_connectors", Map.of("q", "alex@examplecorp.com"), "ok", "done");
        }
    }

    @Test
    void tokenVaultRoundTripAndPrincipalAcl() {
        AppConfig config = baseConfig();
        config.security.oauth.store = temp.resolve("oauth.sqlite").toString();
        try (TokenVault vault = new TokenVault(config)) {
            vault.put("jira", "access-1", "refresh-1", Instant.now().plusSeconds(60));
            var stored = vault.get("jira").orElseThrow();
            assertEquals("access-1", stored.accessToken());
            assertEquals("refresh-1", stored.refreshToken());
            assertTrue(vault.get("missing").isEmpty());
        }
        Principal payments = new Principal("pat", "pat", List.of("payments"), Set.of("payments"), false, false);
        assertTrue(payments.canAccess(List.of("payments")));
        assertFalse(payments.canAccess(List.of("sre")));
        assertTrue(payments.canAccess(List.of()));
        assertTrue(Principal.localUser().canAccess(List.of("sre")));
        assertFalse(Principal.anonymousHttp().admin());
    }

    @Test
    void kbAclHidesOtherTeamDocuments() {
        AppConfig config = baseConfig();
        config.security.kb.enforce = true;
        OpsFacade facade = facade(config);
        AuthContext.set(new Principal("pat", "pat", List.of(), Set.of("payments"), false, false));
        try {
            String joined = String.valueOf(facade.kbSearch("redis", 5).get("hits")).toLowerCase();
            assertFalse(joined.contains("sre-only-secret"));
            assertTrue(joined.contains("redis") || joined.contains("checkout"));
        } finally {
            AuthContext.clear();
        }
    }

    private void expire(AppConfig config, String id) throws Exception {
        Path db = config.dataDir.resolve("approvals.sqlite");
        if (!java.nio.file.Files.exists(db)) {
            db = Path.of(config.security.audit.sqlitePath).getParent().resolve("approvals.sqlite");
        }
        // ApprovalService stores next to the audit sqlite file name pattern used by open().
        try (var connection = DriverManager.getConnection(approvalUrl(config));
             var ps = connection.prepareStatement("UPDATE pending_actions SET expires_at=? WHERE id=?")) {
            ps.setString(1, Instant.now().minusSeconds(30).toString());
            ps.setString(2, id);
            ps.executeUpdate();
        }
    }

    private String approvalUrl(AppConfig config) {
        return "jdbc:sqlite:" + config.dataDir.resolve("approvals.sqlite").toAbsolutePath();
    }

    private AppConfig baseConfig() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.plugins.directory = temp.resolve("no-plugins").toString();
        config.security.audit.sqlitePath = temp.resolve("audit.sqlite").toString();
        return config;
    }

    private OpsFacade facade(AppConfig config) {
        SecretRedactor redactor = new SecretRedactor();
        JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor), redactor);
        ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
        KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
        kb.ingest();
        return new OpsFacade(config, registry, kb, new io.oncalllens.metrics.MetricsRegistry(config, http, Clock.systemUTC()),
                new io.oncalllens.change.ChangeRegistry(config, http, Clock.systemUTC(), redactor));
    }
}
