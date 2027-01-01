package io.oncalllens.security;

import io.oncalllens.config.AppConfig;
import io.oncalllens.json.Jsons;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.util.Map;

public final class AuditLog implements AutoCloseable {
    private final boolean enabled;
    private final AppConfig config;
    private Connection connection;
    private final Path jsonl;
    private final PiiRedactor redactor;

    public AuditLog(AppConfig config, PiiRedactor redactor) {
        this.enabled = config.security.audit.enabled;
        this.config = config;
        this.redactor = redactor;
        this.jsonl = AppConfig.notBlank(config.security.audit.jsonlPath)
                ? Path.of(config.security.audit.jsonlPath)
                : null;
        this.connection = enabled ? open(config) : null;
        if (connection != null) {
            init();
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
        connection = open(config);
        init();
    }

    public synchronized void record(Principal principal, String tool, Map<String, Object> params, String status, String detail) {
        if (!enabled) {
            return;
        }
        String user = principal == null ? "unknown" : principal.username();
        String subject = principal == null ? "" : principal.subject();
        String paramJson = redactor == null ? Jsons.stringify(params) : redactor.redact(Jsons.stringify(params == null ? Map.of() : params));
        String safeDetail = redactor == null ? detail : redactor.redact(detail == null ? "" : detail);
        Instant at = Instant.now();
        if (connection != null) {
            try {
                insert(at, subject, user, tool, paramJson, status, safeDetail);
            } catch (Exception first) {
                try {
                    reconnect();
                    insert(at, subject, user, tool, paramJson, status, safeDetail);
                } catch (Exception e) {
                    throw new IllegalStateException("Failed to append audit log", e);
                }
            }
        }
        if (jsonl != null) {
            try {
                if (jsonl.getParent() != null) {
                    Files.createDirectories(jsonl.getParent());
                }
                String line = Jsons.stringify(Map.of(
                        "at", at.toString(),
                        "subject", subject,
                        "username", user,
                        "tool", tool,
                        "params", paramJson,
                        "status", status,
                        "detail", safeDetail == null ? "" : safeDetail
                )) + "\n";
                Files.writeString(jsonl, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (Exception e) {
                throw new IllegalStateException("Failed to append audit JSONL", e);
            }
        }
    }

    private void insert(Instant at, String subject, String user, String tool, String paramJson, String status, String detail)
            throws Exception {
        try (PreparedStatement ps = live().prepareStatement(
                "INSERT INTO audit_log(at, subject, username, tool, params, status, detail) VALUES (?,?,?,?,?,?,?)")) {
            ps.setString(1, at.toString());
            ps.setString(2, subject);
            ps.setString(3, user);
            ps.setString(4, tool);
            ps.setString(5, paramJson);
            ps.setString(6, status);
            ps.setString(7, detail);
            ps.executeUpdate();
        }
    }

    private Connection open(AppConfig config) {
        try {
            if ("postgres".equalsIgnoreCase(config.security.audit.storage)
                    || "postgresql".equalsIgnoreCase(config.security.audit.storage)) {
                String url = AppConfig.notBlank(config.security.audit.postgresUrl)
                        ? config.security.audit.postgresUrl : config.kb.postgresUrl;
                return DriverManager.getConnection(url,
                        AppConfig.notBlank(config.security.audit.postgresUser) ? config.security.audit.postgresUser : config.kb.postgresUser,
                        AppConfig.notBlank(config.security.audit.postgresPassword) ? config.security.audit.postgresPassword : config.kb.postgresPassword);
            }
            Path path = Path.of(config.security.audit.sqlitePath);
            if (!path.isAbsolute()) {
                path = config.dataDir.resolve(path.getFileName() == null ? "audit.sqlite" : path.getFileName().toString());
            }
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            return DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to open audit store", e);
        }
    }

    private void init() {
        try (Statement st = live().createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS audit_log (
                      id INTEGER PRIMARY KEY AUTOINCREMENT,
                      at TEXT NOT NULL,
                      subject TEXT NOT NULL,
                      username TEXT NOT NULL,
                      tool TEXT NOT NULL,
                      params TEXT NOT NULL,
                      status TEXT NOT NULL,
                      detail TEXT NOT NULL
                    )
                    """);
        } catch (Exception e) {
            try (Statement st = live().createStatement()) {
                st.execute("""
                        CREATE TABLE IF NOT EXISTS audit_log (
                          id BIGSERIAL PRIMARY KEY,
                          at TEXT NOT NULL,
                          subject TEXT NOT NULL,
                          username TEXT NOT NULL,
                          tool TEXT NOT NULL,
                          params TEXT NOT NULL,
                          status TEXT NOT NULL,
                          detail TEXT NOT NULL
                        )
                        """);
            } catch (Exception inner) {
                throw new IllegalStateException("Failed to initialise audit schema", inner);
            }
            enforceAppendOnly();
        }
    }

    private void enforceAppendOnly() {
        try (Statement st = live().createStatement()) {
            st.execute("""
                    CREATE OR REPLACE FUNCTION audit_log_append_only() RETURNS trigger AS $$
                    BEGIN
                      RAISE EXCEPTION 'audit_log is append-only';
                    END;
                    $$ LANGUAGE plpgsql
                    """);
            st.execute("DROP TRIGGER IF EXISTS audit_log_no_update ON audit_log");
            st.execute("""
                    CREATE TRIGGER audit_log_no_update
                    BEFORE UPDATE OR DELETE ON audit_log
                    FOR EACH ROW EXECUTE PROCEDURE audit_log_append_only()
                    """);
        } catch (Exception ignored) {
            // SQLite and older Postgres setups keep application-level append-only inserts.
        }
    }

    @Override
    public void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (Exception ignored) {
            }
        }
    }
}
