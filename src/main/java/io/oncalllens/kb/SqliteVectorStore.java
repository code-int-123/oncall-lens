package io.oncalllens.kb;

import io.oncalllens.model.Models.KbHit;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class SqliteVectorStore implements AutoCloseable {
    private final Connection connection;

    public SqliteVectorStore(Path dbPath) {
        try {
            if (dbPath.getParent() != null) {
                Files.createDirectories(dbPath.getParent());
            }
            this.connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath());
            try (Statement st = connection.createStatement()) {
                st.execute("""
                        CREATE TABLE IF NOT EXISTS chunks (
                          id INTEGER PRIMARY KEY AUTOINCREMENT,
                          document_id TEXT NOT NULL,
                          title TEXT NOT NULL,
                          source TEXT NOT NULL,
                          path TEXT NOT NULL,
                          excerpt TEXT NOT NULL,
                          embedding BLOB NOT NULL
                        )
                        """);
                st.execute("CREATE INDEX IF NOT EXISTS idx_chunks_doc ON chunks(document_id)");
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to open SQLite vector store " + dbPath, e);
        }
    }

    public synchronized void clear() {
        try (Statement st = connection.createStatement()) {
            st.execute("DELETE FROM chunks");
        } catch (Exception e) {
            throw new IllegalStateException("Failed to clear vector store", e);
        }
    }

    public synchronized void upsert(String documentId, String title, String source, String path, String excerpt, float[] embedding) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO chunks(document_id, title, source, path, excerpt, embedding) VALUES (?,?,?,?,?,?)")) {
            ps.setString(1, documentId);
            ps.setString(2, title);
            ps.setString(3, source);
            ps.setString(4, path);
            ps.setString(5, excerpt);
            ps.setBytes(6, toBytes(embedding));
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to insert chunk", e);
        }
    }

    public synchronized int size() {
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM chunks")) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to count chunks", e);
        }
    }

    public synchronized List<KbHit> search(float[] query, String queryText, int limit) {
        List<Scored> scored = new ArrayList<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery("SELECT document_id, title, source, path, excerpt, embedding FROM chunks")) {
            while (rs.next()) {
                float[] embedding = fromBytes(rs.getBytes("embedding"));
                double cosine = cosine(query, embedding);
                double keyword = keywordScore(queryText, rs.getString("title") + " " + rs.getString("excerpt"));
                double score = 0.65 * cosine + 0.35 * keyword;
                scored.add(new Scored(new KbHit(
                        rs.getString("document_id"),
                        rs.getString("title"),
                        rs.getString("source"),
                        rs.getString("path"),
                        excerpt(rs.getString("excerpt")),
                        round(score)
                ), score));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Vector search failed", e);
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        return scored.stream().limit(Math.max(1, limit)).map(Scored::hit).toList();
    }

    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (Exception ignored) {
        }
    }

    static double cosine(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || b.length == 0) {
            return 0;
        }
        int n = Math.min(a.length, b.length);
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < n; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na == 0 || nb == 0) {
            return 0;
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    static double keywordScore(String query, String text) {
        if (query == null || text == null) {
            return 0;
        }
        String hay = text.toLowerCase(Locale.ROOT);
        String[] tokens = query.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        int hits = 0;
        int total = 0;
        for (String token : tokens) {
            if (token.length() < 3) {
                continue;
            }
            total++;
            if (hay.contains(token)) {
                hits++;
            }
        }
        return total == 0 ? 0 : (double) hits / total;
    }

    private static String excerpt(String text) {
        if (text == null) {
            return "";
        }
        String compact = text.replaceAll("\\s+", " ").trim();
        return compact.length() > 400 ? compact.substring(0, 400) + "…" : compact;
    }

    private static double round(double value) {
        return Math.round(value * 1000.0) / 1000.0;
    }

    private static byte[] toBytes(float[] vector) {
        ByteBuffer buf = ByteBuffer.allocate(vector.length * 4);
        for (float v : vector) {
            buf.putFloat(v);
        }
        return buf.array();
    }

    private static float[] fromBytes(byte[] bytes) {
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        float[] vector = new float[bytes.length / 4];
        for (int i = 0; i < vector.length; i++) {
            vector[i] = buf.getFloat();
        }
        return vector;
    }

    private record Scored(KbHit hit, double score) {}
}
