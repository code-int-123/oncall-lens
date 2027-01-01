package io.oncalllens.topology;

import io.oncalllens.config.AppConfig;
import io.oncalllens.topology.TopologyModels.Edge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class TopologyStore implements AutoCloseable {
    private final Connection connection;

    public TopologyStore(AppConfig config) {
        this.connection = open(config);
        init();
    }

    private static Connection open(AppConfig config) {
        try {
            Path path = Path.of(config.topology.store);
            if (!path.isAbsolute()) {
                path = config.dataDir.resolve(path.getFileName() == null ? "topology.sqlite" : path.getFileName().toString());
            }
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            return DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath());
        } catch (Exception e) {
            throw new IllegalStateException("Unable to open topology store", e);
        }
    }

    private void init() {
        try (Statement st = connection.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS edges (
                      src TEXT, dst TEXT, kind TEXT, source TEXT, observed_at TEXT
                    )
                    """);
        } catch (Exception e) {
            throw new IllegalStateException("Unable to init topology store", e);
        }
    }

    public synchronized void record(Edge edge) {
        if (edge == null || blank(edge.from()) || blank(edge.to()) || edge.from().equals(edge.to())) {
            return;
        }
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO edges(src, dst, kind, source, observed_at) VALUES (?,?,?,?,?)")) {
            ps.setString(1, edge.from());
            ps.setString(2, edge.to());
            ps.setString(3, edge.kind());
            ps.setString(4, edge.source());
            ps.setString(5, (edge.observedAt() == null ? Instant.now() : edge.observedAt()).toString());
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Unable to record topology edge", e);
        }
    }

    public synchronized List<Edge> edgesAt(Instant at) {
        Instant when = at == null ? Instant.now() : at;
        List<Edge> edges = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT src, dst, kind, source, observed_at FROM edges WHERE observed_at <= ? ORDER BY observed_at")) {
            ps.setString(1, when.toString());
            try (ResultSet rs = ps.executeQuery()) {
                Set<String> latest = new LinkedHashSet<>();
                List<Edge> all = new ArrayList<>();
                while (rs.next()) {
                    all.add(new Edge(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            Instant.parse(rs.getString(5))));
                }
                for (int i = all.size() - 1; i >= 0; i--) {
                    Edge edge = all.get(i);
                    String key = edge.from() + "->" + edge.to() + ":" + edge.kind();
                    if (latest.add(key)) {
                        edges.add(edge);
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Unable to read topology", e);
        }
        return edges;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (Exception ignored) {
        }
    }
}
