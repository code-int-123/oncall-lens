package io.oncalllens.memory;

import io.oncalllens.config.AppConfig;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class IncidentMemoryStore implements AutoCloseable {
    private final Connection connection;

    public IncidentMemoryStore(AppConfig config) {
        this.connection = open(config);
        init();
    }

    public record StoredIncident(
            String id,
            String service,
            String title,
            String symptoms,
            String errorSignature,
            String changeType,
            String resolution,
            String report,
            String teams,
            Instant resolvedAt
    ) {}

    private static Connection open(AppConfig config) {
        try {
            Path path = Path.of(config.memory.store);
            if (!path.isAbsolute()) {
                path = config.dataDir.resolve(path.getFileName() == null ? "incidents.sqlite" : path.getFileName().toString());
            }
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            return DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath());
        } catch (Exception e) {
            throw new IllegalStateException("Unable to open incident memory", e);
        }
    }

    private void init() {
        try (Statement st = connection.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS incidents (
                      id TEXT PRIMARY KEY,
                      service TEXT,
                      title TEXT,
                      symptoms TEXT,
                      error_signature TEXT,
                      change_type TEXT,
                      resolution TEXT,
                      report TEXT,
                      teams TEXT,
                      resolved_at TEXT
                    )
                    """);
            st.execute("""
                    CREATE TABLE IF NOT EXISTS feedback (
                      incident_id TEXT,
                      suggestion TEXT,
                      rating TEXT,
                      at TEXT
                    )
                    """);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to init incident memory", e);
        }
    }

    public synchronized void upsert(StoredIncident incident) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT OR REPLACE INTO incidents(id, service, title, symptoms, error_signature, change_type, resolution, report, teams, resolved_at) VALUES (?,?,?,?,?,?,?,?,?,?)")) {
            ps.setString(1, incident.id());
            ps.setString(2, incident.service());
            ps.setString(3, incident.title());
            ps.setString(4, incident.symptoms());
            ps.setString(5, incident.errorSignature());
            ps.setString(6, incident.changeType());
            ps.setString(7, incident.resolution());
            ps.setString(8, incident.report());
            ps.setString(9, incident.teams());
            ps.setString(10, (incident.resolvedAt() == null ? Instant.now() : incident.resolvedAt()).toString());
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to store incident memory", e);
        }
    }

    public synchronized List<StoredIncident> all() {
        List<StoredIncident> out = new ArrayList<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, service, title, symptoms, error_signature, change_type, resolution, report, teams, resolved_at FROM incidents")) {
            while (rs.next()) {
                out.add(new StoredIncident(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
                        Instant.parse(rs.getString(10))));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read incident memory", e);
        }
        return out;
    }

    public synchronized void feedback(String incidentId, String suggestion, String rating) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO feedback(incident_id, suggestion, rating, at) VALUES (?,?,?,?)")) {
            ps.setString(1, incidentId);
            ps.setString(2, suggestion);
            ps.setString(3, rating);
            ps.setString(4, Instant.now().toString());
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to store feedback", e);
        }
    }

    public synchronized void delete(String incidentId) {
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM incidents WHERE id = ?")) {
            ps.setString(1, incidentId);
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to delete incident memory", e);
        }
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM feedback WHERE incident_id = ?")) {
            ps.setString(1, incidentId);
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to delete incident feedback", e);
        }
    }

    public synchronized int purgeBefore(Instant cutoff) {
        try (PreparedStatement ps = connection.prepareStatement("DELETE FROM incidents WHERE resolved_at < ?")) {
            ps.setString(1, cutoff.toString());
            return ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to purge incident memory", e);
        }
    }

    public synchronized double feedbackBoost(String incidentId) {
        double score = 0;
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT rating FROM feedback WHERE incident_id = ?")) {
            ps.setString(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String rating = rs.getString(1);
                    if ("helpful".equalsIgnoreCase(rating)) {
                        score += 0.15;
                    } else if ("wrong".equalsIgnoreCase(rating)) {
                        score -= 0.25;
                    }
                }
            }
        } catch (Exception e) {
            return 0;
        }
        return score;
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (Exception ignored) {
        }
    }
}
