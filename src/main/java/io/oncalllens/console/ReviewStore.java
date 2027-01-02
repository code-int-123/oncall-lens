package io.oncalllens.console;

import io.oncalllens.config.AppConfig;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class ReviewStore implements AutoCloseable {
    private final Connection connection;

    public ReviewStore(AppConfig config) {
        this.connection = open(config);
        init();
    }

    private static Connection open(AppConfig config) {
        try {
            Path path = Path.of(config.console.store);
            if (!path.isAbsolute()) {
                path = config.dataDir.resolve(path.getFileName() == null ? "reviews.sqlite" : path.getFileName().toString());
            }
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            return DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath());
        } catch (Exception e) {
            throw new IllegalStateException("Unable to open review store", e);
        }
    }

    private void init() {
        try (Statement st = connection.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS reviews (
                      incident_id TEXT PRIMARY KEY,
                      service TEXT,
                      body TEXT,
                      status TEXT,
                      teams TEXT,
                      updated_at TEXT
                    )
                    """);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to init review store", e);
        }
    }

    public synchronized void save(String incidentId, String service, String body, String status, String teams) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO reviews(incident_id, service, body, status, teams, updated_at) VALUES (?,?,?,?,?,?) "
                        + "ON CONFLICT(incident_id) DO UPDATE SET service=excluded.service, body=excluded.body, "
                        + "status=excluded.status, teams=excluded.teams, updated_at=excluded.updated_at")) {
            ps.setString(1, incidentId);
            ps.setString(2, service);
            ps.setString(3, body);
            ps.setString(4, status);
            ps.setString(5, teams == null ? "" : teams);
            ps.setString(6, Instant.now().toString());
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to save review", e);
        }
    }

    public synchronized Optional<Map<String, Object>> get(String incidentId) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT incident_id, service, body, status, teams, updated_at FROM reviews WHERE incident_id = ?")) {
            ps.setString(1, incidentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("incidentId", rs.getString(1));
                row.put("service", rs.getString(2));
                row.put("body", rs.getString(3));
                row.put("status", rs.getString(4));
                row.put("teams", rs.getString(5));
                row.put("updatedAt", rs.getString(6));
                return Optional.of(row);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read review", e);
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (Exception ignored) {
        }
    }
}
