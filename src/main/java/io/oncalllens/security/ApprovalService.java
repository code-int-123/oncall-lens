package io.oncalllens.security;

import io.oncalllens.config.AppConfig;
import io.oncalllens.json.Jsons;
import io.oncalllens.tools.OpsFacade;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ApprovalService implements AutoCloseable {
    private final AppConfig config;
    private final Connection connection;
    private final AuditLog audit;
    private OpsFacade facade;

    public ApprovalService(AppConfig config, AuditLog audit) {
        this.config = config;
        this.audit = audit;
        this.connection = open(config);
        init();
    }

    public void setFacade(OpsFacade facade) {
        this.facade = facade;
    }

    public boolean required() {
        return config.writesEnabled && config.security.approvals.required;
    }

    public synchronized Map<String, Object> preview(String tool, Map<String, Object> params, Principal requester) {
        expireOld();
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Instant expires = now.plusSeconds(Math.max(1, config.security.approvals.expiryMinutes) * 60L);
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO pending_actions(id, tool, params, requester, requester_sub, status, created_at, expires_at) VALUES (?,?,?,?,?,?,?,?)")) {
            ps.setString(1, id);
            ps.setString(2, tool);
            ps.setString(3, Jsons.stringify(params == null ? Map.of() : params));
            ps.setString(4, requester == null ? "local" : requester.username());
            ps.setString(5, requester == null ? "local" : requester.subject());
            ps.setString(6, "pending");
            ps.setString(7, now.toString());
            ps.setString(8, expires.toString());
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create pending action", e);
        }
        if (audit != null) {
            audit.record(requester, tool, params, "pending", id);
        }
        Map<String, Object> preview = new LinkedHashMap<>();
        preview.put("dryRun", true);
        preview.put("pendingActionId", id);
        preview.put("tool", tool);
        preview.put("params", params == null ? Map.of() : params);
        preview.put("expiresAt", expires.toString());
        preview.put("status", "pending");
        preview.put("message", "Write preview only. An approver must call approve_action or POST /approvals/" + id + ".");
        return preview;
    }

    public synchronized Map<String, Object> approve(String id, Principal approver) {
        expireOld();
        Pending pending = load(id);
        if (pending == null) {
            throw new IllegalArgumentException("Unknown pending action: " + id);
        }
        if (!"pending".equals(pending.status)) {
            throw new IllegalStateException("Action " + id + " is " + pending.status);
        }
        if (Instant.parse(pending.expiresAt).isBefore(Instant.now())) {
            update(id, "expired", approver, "expired");
            throw new IllegalStateException("Action " + id + " expired");
        }
        String approverName = approver == null ? "local" : approver.username();
        String approverSub = approver == null ? "local" : approver.subject();
        if (!config.security.approvals.allowSelfApprove
                && (approverSub.equals(pending.requesterSub) || approverName.equals(pending.requester))) {
            throw new SecurityException("Approver must be a different user");
        }
        if (facade == null) {
            throw new IllegalStateException("Approval executor is not ready");
        }
        Map<String, Object> result = executeApproved(pending.tool, pending.params);
        update(id, "approved", approver, Jsons.stringify(result));
        if (audit != null) {
            audit.record(approver, "approve_action", Map.of("id", id, "tool", pending.tool), "approved", pending.tool);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("pendingActionId", id);
        out.put("status", "approved");
        out.put("approver", approverName);
        out.put("result", result);
        return out;
    }

    private Map<String, Object> executeApproved(String tool, Map<String, Object> params) {
        Map<String, Object> args = params == null ? Map.of() : params;
        if ("forget_user_data".equals(tool)) {
            Object username = args.get("username");
            int updated = audit == null || username == null ? 0 : audit.forgetUser(String.valueOf(username));
            return Map.of("ok", true, "updated", updated);
        }
        if ("purge_expired_audit".equals(tool)) {
            int days = config.security.audit.retentionDays;
            int deleted = audit == null ? 0 : audit.purgeOlderThan(days);
            return Map.of("ok", true, "deleted", deleted, "retentionDays", days);
        }
        return facade.executeWrite(tool, args);
    }

    public synchronized List<Map<String, Object>> listPending() {
        expireOld();
        List<Map<String, Object>> out = new ArrayList<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, tool, params, requester, status, created_at, expires_at FROM pending_actions WHERE status='pending' ORDER BY created_at")) {
            while (rs.next()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", rs.getString("id"));
                row.put("tool", rs.getString("tool"));
                row.put("params", Jsons.parse(rs.getString("params")));
                row.put("requester", rs.getString("requester"));
                row.put("status", rs.getString("status"));
                row.put("createdAt", rs.getString("created_at"));
                row.put("expiresAt", rs.getString("expires_at"));
                out.add(row);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to list pending actions", e);
        }
        return out;
    }

    private void expireOld() {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE pending_actions SET status='expired' WHERE status='pending' AND expires_at < ?")) {
            ps.setString(1, Instant.now().toString());
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to expire pending actions", e);
        }
    }

    private Pending load(String id) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT id, tool, params, requester, requester_sub, status, expires_at FROM pending_actions WHERE id=?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                @SuppressWarnings("unchecked")
                Map<String, Object> params = Jsons.MAPPER.convertValue(Jsons.parse(rs.getString("params")), Map.class);
                return new Pending(rs.getString("id"), rs.getString("tool"), params, rs.getString("requester"),
                        rs.getString("requester_sub"), rs.getString("status"), rs.getString("expires_at"));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load pending action", e);
        }
    }

    private void update(String id, String status, Principal approver, String result) {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE pending_actions SET status=?, approver=?, result=?, decided_at=? WHERE id=?")) {
            ps.setString(1, status);
            ps.setString(2, approver == null ? "" : approver.username());
            ps.setString(3, result == null ? "" : result);
            ps.setString(4, Instant.now().toString());
            ps.setString(5, id);
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to update pending action", e);
        }
    }

    private Connection open(AppConfig config) {
        try {
            Path path = config.dataDir.resolve("approvals.sqlite");
            Files.createDirectories(config.dataDir);
            return DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to open approval store", e);
        }
    }

    private void init() {
        try (Statement st = connection.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS pending_actions (
                      id TEXT PRIMARY KEY,
                      tool TEXT NOT NULL,
                      params TEXT NOT NULL,
                      requester TEXT NOT NULL,
                      requester_sub TEXT NOT NULL,
                      status TEXT NOT NULL,
                      created_at TEXT NOT NULL,
                      expires_at TEXT NOT NULL,
                      approver TEXT,
                      result TEXT,
                      decided_at TEXT
                    )
                    """);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialise approval schema", e);
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (Exception ignored) {
        }
    }

    private record Pending(String id, String tool, Map<String, Object> params, String requester, String requesterSub,
                           String status, String expiresAt) {}
}
