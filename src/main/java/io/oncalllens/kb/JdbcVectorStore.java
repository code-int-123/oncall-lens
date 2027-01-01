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

public final class JdbcVectorStore implements VectorStore {
    enum Dialect { SQLITE, POSTGRES }

    private Connection connection;
    private final Dialect dialect;
    private final Path sqlitePath;
    private final String postgresUrl;
    private final String postgresUser;
    private final String postgresPassword;

    private JdbcVectorStore(Dialect dialect, Path sqlitePath, String postgresUrl, String postgresUser, String postgresPassword) {
        this.dialect = dialect;
        this.sqlitePath = sqlitePath;
        this.postgresUrl = postgresUrl;
        this.postgresUser = postgresUser;
        this.postgresPassword = postgresPassword;
        this.connection = open();
        initSchema();
    }

    public static JdbcVectorStore sqlite(Path dbPath) {
        try {
            if (dbPath.getParent() != null) {
                Files.createDirectories(dbPath.getParent());
            }
            return new JdbcVectorStore(Dialect.SQLITE, dbPath, null, null, null);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to open SQLite vector store " + dbPath, e);
        }
    }

    public static JdbcVectorStore postgres(String url, String user, String password) {
        try {
            return new JdbcVectorStore(Dialect.POSTGRES, null, url, user == null ? "" : user, password == null ? "" : password);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to open Postgres vector store", e);
        }
    }

    private Connection open() {
        try {
            if (dialect == Dialect.POSTGRES) {
                return DriverManager.getConnection(postgresUrl, postgresUser, postgresPassword);
            }
            return DriverManager.getConnection("jdbc:sqlite:" + sqlitePath.toAbsolutePath());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to open vector store", e);
        }
    }

    private Connection live() {
        try {
            if (connection != null && !connection.isClosed() && connection.isValid(2)) {
                return connection;
            }
        } catch (Exception ignored) {
            // reconnect below
        }
        reconnect();
        return connection;
    }

    private void reconnect() {
        try {
            if (connection != null) {
                connection.close();
            }
        } catch (Exception ignored) {
        }
        connection = open();
        initSchema();
    }

    private void initSchema() {
        String ddl = dialect == Dialect.POSTGRES
                ? """
                  CREATE TABLE IF NOT EXISTS chunks (
                    id BIGSERIAL PRIMARY KEY,
                    document_id TEXT NOT NULL,
                    title TEXT NOT NULL,
                    source TEXT NOT NULL,
                    path TEXT NOT NULL,
                    excerpt TEXT NOT NULL,
                    embedding BYTEA NOT NULL,
                    allowed_teams TEXT NOT NULL DEFAULT ''
                  )
                  """
                : """
                  CREATE TABLE IF NOT EXISTS chunks (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    document_id TEXT NOT NULL,
                    title TEXT NOT NULL,
                    source TEXT NOT NULL,
                    path TEXT NOT NULL,
                    excerpt TEXT NOT NULL,
                    embedding BLOB NOT NULL,
                    allowed_teams TEXT NOT NULL DEFAULT ''
                  )
                  """;
        try (Statement st = live().createStatement()) {
            st.execute(ddl);
            try {
                st.execute("ALTER TABLE chunks ADD COLUMN allowed_teams TEXT NOT NULL DEFAULT ''");
            } catch (Exception ignored) {
                // column already exists on upgraded stores
            }
            st.execute("CREATE INDEX IF NOT EXISTS idx_chunks_doc ON chunks(document_id)");
            st.execute("""
                    CREATE TABLE IF NOT EXISTS index_meta (
                      key TEXT PRIMARY KEY,
                      value TEXT NOT NULL
                    )
                    """);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialise vector store schema", e);
        }
    }

    @Override
    public synchronized void clear() {
        try {
            clearOnce();
        } catch (Exception first) {
            reconnect();
            try {
                clearOnce();
            } catch (Exception e) {
                throw new IllegalStateException("Failed to clear vector store", e);
            }
        }
    }

    private void clearOnce() throws Exception {
        try (Statement st = live().createStatement()) {
            st.execute("DELETE FROM chunks");
            st.execute("DELETE FROM index_meta");
        }
    }

    @Override
    public synchronized void upsert(String documentId, String title, String source, String path, String excerpt, float[] embedding) {
        upsert(documentId, title, source, path, excerpt, embedding, "");
    }

    @Override
    public synchronized void upsert(String documentId, String title, String source, String path, String excerpt, float[] embedding,
                                    String allowedTeams) {
        try {
            upsertOnce(documentId, title, source, path, excerpt, embedding, allowedTeams);
        } catch (Exception first) {
            reconnect();
            try {
                upsertOnce(documentId, title, source, path, excerpt, embedding, allowedTeams);
            } catch (Exception e) {
                throw new IllegalStateException("Failed to insert chunk", e);
            }
        }
    }

    private void upsertOnce(String documentId, String title, String source, String path, String excerpt, float[] embedding,
                            String allowedTeams) throws Exception {
        try (PreparedStatement ps = live().prepareStatement(
                "INSERT INTO chunks(document_id, title, source, path, excerpt, embedding, allowed_teams) VALUES (?,?,?,?,?,?,?)")) {
            ps.setString(1, documentId);
            ps.setString(2, title);
            ps.setString(3, source);
            ps.setString(4, path);
            ps.setString(5, excerpt);
            ps.setBytes(6, toBytes(embedding));
            ps.setString(7, allowedTeams == null ? "" : allowedTeams);
            ps.executeUpdate();
        }
    }

    @Override
    public synchronized int size() {
        try {
            return sizeOnce();
        } catch (Exception first) {
            reconnect();
            try {
                return sizeOnce();
            } catch (Exception e) {
                throw new IllegalStateException("Failed to count chunks", e);
            }
        }
    }

    private int sizeOnce() throws Exception {
        try (Statement st = live().createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM chunks")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    @Override
    public synchronized List<KbHit> search(float[] query, String queryText, int limit) {
        return search(query, queryText, limit, null, true);
    }

    @Override
    public synchronized List<KbHit> search(float[] query, String queryText, int limit, java.util.Set<String> teams, boolean admin) {
        try {
            return searchOnce(query, queryText, limit, teams, admin);
        } catch (Exception first) {
            reconnect();
            try {
                return searchOnce(query, queryText, limit, teams, admin);
            } catch (Exception e) {
                throw new IllegalStateException("Vector search failed", e);
            }
        }
    }

    private List<KbHit> searchOnce(float[] query, String queryText, int limit, java.util.Set<String> teams, boolean admin)
            throws Exception {
        List<Scored> scored = new ArrayList<>();
        try (Statement st = live().createStatement();
             ResultSet rs = st.executeQuery("SELECT document_id, title, source, path, excerpt, embedding, allowed_teams FROM chunks")) {
            while (rs.next()) {
                if (!visible(rs.getString("allowed_teams"), teams, admin)) {
                    continue;
                }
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
        }
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        return scored.stream().limit(Math.max(1, limit)).map(Scored::hit).toList();
    }

    @Override
    public synchronized IndexMeta meta() {
        try {
            return metaOnce();
        } catch (Exception first) {
            reconnect();
            try {
                return metaOnce();
            } catch (Exception e) {
                throw new IllegalStateException("Failed to read index metadata", e);
            }
        }
    }

    private IndexMeta metaOnce() throws Exception {
        try (Statement st = live().createStatement();
             ResultSet rs = st.executeQuery("SELECT key, value FROM index_meta")) {
            String provider = null;
            String model = null;
            Integer dimension = null;
            while (rs.next()) {
                switch (rs.getString("key")) {
                    case "provider" -> provider = rs.getString("value");
                    case "model" -> model = rs.getString("value");
                    case "dimension" -> dimension = Integer.parseInt(rs.getString("value"));
                    default -> {
                    }
                }
            }
            if (provider == null || model == null || dimension == null) {
                return null;
            }
            return new IndexMeta(provider, model, dimension);
        }
    }

    @Override
    public synchronized void saveMeta(IndexMeta meta) {
        if (meta == null) {
            return;
        }
        try (Statement st = live().createStatement()) {
            st.execute("DELETE FROM index_meta");
        } catch (Exception first) {
            reconnect();
            try (Statement st = live().createStatement()) {
                st.execute("DELETE FROM index_meta");
            } catch (Exception e) {
                throw new IllegalStateException("Failed to reset index metadata", e);
            }
        }
        putMeta("provider", meta.provider());
        putMeta("model", meta.model());
        putMeta("dimension", String.valueOf(meta.dimension()));
    }

    private void putMeta(String key, String value) {
        String sql = dialect == Dialect.POSTGRES
                ? "INSERT INTO index_meta(key, value) VALUES (?,?) ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value"
                : "INSERT OR REPLACE INTO index_meta(key, value) VALUES (?,?)";
        try (PreparedStatement ps = live().prepareStatement(sql)) {
            ps.setString(1, key);
            ps.setString(2, value == null ? "" : value);
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to write index metadata", e);
        }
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

    static boolean visible(String allowedTeams, java.util.Set<String> teams, boolean admin) {
        if (admin || teams == null || teams.contains("*")) {
            return true;
        }
        if (allowedTeams == null || allowedTeams.isBlank()) {
            return true;
        }
        for (String team : allowedTeams.split(",")) {
            if (teams.contains(team.trim())) {
                return true;
            }
        }
        return false;
    }

    private record Scored(KbHit hit, double score) {}
}
