package io.oncalllens.webhook;

import io.oncalllens.config.AppConfig;
import io.oncalllens.json.Jsons;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class WebhookInbox implements AutoCloseable {
    private final Connection connection;

    public WebhookInbox(AppConfig config) {
        this.connection = open(config);
        init();
    }

    private static Connection open(AppConfig config) {
        try {
            Path path = config.dataDir.resolve("webhooks.sqlite");
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            return DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath());
        } catch (Exception e) {
            throw new IllegalStateException("Unable to open webhook inbox", e);
        }
    }

    private void init() {
        try (Statement st = connection.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS deliveries (
                      delivery_id TEXT PRIMARY KEY,
                      source TEXT,
                      incident_id TEXT,
                      service TEXT,
                      title TEXT,
                      status TEXT,
                      occurred_at TEXT,
                      raw TEXT,
                      applied INTEGER DEFAULT 0
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS investigations (
                      id TEXT PRIMARY KEY,
                      incident_id TEXT,
                      service TEXT,
                      status TEXT,
                      mode TEXT,
                      started_at TEXT,
                      finished_at TEXT,
                      report TEXT,
                      audit TEXT
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS posts (
                      post_key TEXT PRIMARY KEY,
                      incident_id TEXT,
                      destination TEXT,
                      at TEXT
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS flags (
                      incident_id TEXT PRIMARY KEY,
                      pending_retrigger INTEGER DEFAULT 0,
                      resolved_during INTEGER DEFAULT 0
                    )
                    """);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to init webhook inbox", e);
        }
    }

    public synchronized boolean insert(WebhookEvent event) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR IGNORE INTO deliveries(delivery_id, source, incident_id, service, title, status, occurred_at, raw, applied) VALUES (?,?,?,?,?,?,?,?,0)")) {
            ps.setString(1, event.deliveryId());
            ps.setString(2, event.source());
            ps.setString(3, event.incidentId());
            ps.setString(4, event.service());
            ps.setString(5, event.title());
            ps.setString(6, event.status());
            ps.setString(7, event.occurredAt() == null ? Instant.now().toString() : event.occurredAt().toString());
            ps.setString(8, event.raw());
            return ps.executeUpdate() == 1;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to store webhook delivery", e);
        }
    }

    public synchronized List<WebhookEvent> ordered(String incidentId) {
        List<WebhookEvent> events = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT source, delivery_id, incident_id, service, title, status, occurred_at, raw FROM deliveries WHERE incident_id = ?")) {
            ps.setString(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    events.add(new WebhookEvent(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getString(6), Instant.parse(rs.getString(7)), rs.getString(8)));
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read webhook deliveries", e);
        }
        events.sort(Comparator.comparing(WebhookEvent::occurredAt, Comparator.nullsLast(Instant::compareTo))
                .thenComparing(WebhookEvent::resolved)
                .thenComparing(WebhookEvent::deliveryId));
        return events;
    }

    public synchronized String latestStatus(String incidentId) {
        List<WebhookEvent> events = ordered(incidentId);
        return events.isEmpty() ? "" : events.getLast().status();
    }

    public synchronized boolean alreadyInvestigated(String incidentId, String triggerKey) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT 1 FROM investigations WHERE incident_id = ? AND id = ?")) {
            ps.setString(1, incidentId);
            ps.setString(2, triggerKey);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read investigations", e);
        }
    }

    public synchronized void saveInvestigation(String id, String incidentId, String service, String status,
                                               String mode, String report, String audit) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR REPLACE INTO investigations(id, incident_id, service, status, mode, started_at, finished_at, report, audit) VALUES (?,?,?,?,?,?,?,?,?)")) {
            Instant now = Instant.now();
            ps.setString(1, id);
            ps.setString(2, incidentId);
            ps.setString(3, service);
            ps.setString(4, status);
            ps.setString(5, mode);
            ps.setString(6, now.toString());
            ps.setString(7, now.toString());
            ps.setString(8, report);
            ps.setString(9, audit);
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to save investigation", e);
        }
    }

    public synchronized List<Map<String, Object>> listInvestigations() {
        List<Map<String, Object>> out = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT id, incident_id, service, status, mode, finished_at FROM investigations ORDER BY finished_at DESC")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> row = new java.util.LinkedHashMap<>();
                    row.put("id", rs.getString(1));
                    row.put("incidentId", rs.getString(2));
                    row.put("service", rs.getString(3));
                    row.put("status", rs.getString(4));
                    row.put("mode", rs.getString(5));
                    row.put("finishedAt", rs.getString(6));
                    out.add(row);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Unable to list investigations", e);
        }
        return out;
    }

    public synchronized String investigationJson(String incidentId) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT id, incident_id, service, status, mode, report, audit FROM investigations WHERE incident_id = ? ORDER BY length(report) DESC, finished_at DESC")) {
            ps.setString(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return "{\"found\":false}";
                }
                return "{\"found\":true,\"id\":" + quote(rs.getString(1)) + ",\"incidentId\":" + quote(rs.getString(2))
                        + ",\"service\":" + quote(rs.getString(3)) + ",\"status\":" + quote(rs.getString(4))
                        + ",\"mode\":" + quote(rs.getString(5)) + ",\"report\":" + jsonOrString(rs.getString(6))
                        + ",\"audit\":" + jsonOrString(rs.getString(7)) + "}";
            }
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read investigation", e);
        }
    }

    public synchronized int investigationCount(String incidentId) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COUNT(*) FROM investigations WHERE incident_id = ? AND status IN ('complete','partial','abandoned')")) {
            ps.setString(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }

    public synchronized boolean running(String incidentId) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT 1 FROM investigations WHERE incident_id = ? AND status = 'running'")) {
            ps.setString(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (Exception e) {
            return false;
        }
    }

    public synchronized void markRunning(String id, String incidentId, String service) {
        saveInvestigation(id, incidentId, service, "running", "pending", "", "[]");
    }

    public synchronized int abandonRunning() {
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE investigations SET status = 'abandoned' WHERE status = 'running'")) {
            return ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to abandon investigations", e);
        }
    }

    public synchronized boolean claimPost(String postKey, String incidentId, String destination) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR IGNORE INTO posts(post_key, incident_id, destination, at) VALUES (?,?,?,?)")) {
            ps.setString(1, postKey);
            ps.setString(2, incidentId);
            ps.setString(3, destination);
            ps.setString(4, Instant.now().toString());
            return ps.executeUpdate() == 1;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to record post", e);
        }
    }

    public synchronized void markPendingRetrigger(String incidentId) {
        flag(incidentId, "pending_retrigger", 1);
    }

    public synchronized boolean consumePendingRetrigger(String incidentId) {
        boolean pending = flagValue(incidentId, "pending_retrigger") == 1;
        if (pending) {
            flag(incidentId, "pending_retrigger", 0);
        }
        return pending;
    }

    public synchronized void markResolvedDuring(String incidentId) {
        flag(incidentId, "resolved_during", 1);
    }

    public synchronized boolean resolvedDuring(String incidentId) {
        return flagValue(incidentId, "resolved_during") == 1;
    }

    public synchronized List<String> abandonedIncidentIds() {
        List<String> ids = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT DISTINCT incident_id FROM investigations WHERE status = 'abandoned'");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getString(1));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read abandoned investigations", e);
        }
        return ids;
    }

    public synchronized int completedInvestigations(String incidentId) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COUNT(*) FROM investigations WHERE incident_id = ? AND status IN ('complete','partial')")) {
            ps.setString(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }

    public synchronized boolean sawResolveThenTrigger(String incidentId) {
        return triggerGenerations(incidentId) > 1;
    }

    public synchronized int triggerGenerations(String incidentId) {
        List<WebhookEvent> events = ordered(incidentId);
        int generations = 0;
        boolean open = false;
        for (WebhookEvent event : events) {
            if (event.triggered() && !open) {
                generations++;
                open = true;
            } else if (event.resolved()) {
                open = false;
            }
        }
        return generations;
    }

    private void flag(String incidentId, String column, int value) {
        try (PreparedStatement upsert = connection.prepareStatement(
                "INSERT INTO flags(incident_id, pending_retrigger, resolved_during) VALUES (?,0,0) ON CONFLICT(incident_id) DO NOTHING")) {
            upsert.setString(1, incidentId);
            upsert.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to init investigation flag", e);
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "UPDATE flags SET " + column + " = ? WHERE incident_id = ?")) {
            ps.setInt(1, value);
            ps.setString(2, incidentId);
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to update investigation flag", e);
        }
    }

    private int flagValue(String incidentId, String column) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT " + column + " FROM flags WHERE incident_id = ?")) {
            ps.setString(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }

    public synchronized int deliveryCount() {
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM deliveries")) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static String jsonOrString(String value) {
        if (value == null || value.isBlank()) {
            return "\"\"";
        }
        String trimmed = value.trim();
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            try {
                Jsons.parse(trimmed);
                return trimmed;
            } catch (RuntimeException ignored) {
                // Plain text such as "[deleted] note" only looks like JSON.
            }
        }
        return quote(value);
    }

    private static String quote(String value) {
        return Jsons.stringify(value == null ? "" : value);
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (Exception ignored) {
        }
    }
}
