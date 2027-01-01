package io.oncalllens.security;

import io.oncalllens.config.AppConfig;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.Base64;
import java.util.EnumSet;
import java.util.Optional;

public final class TokenVault implements AutoCloseable {
    private final Connection connection;
    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    public TokenVault(AppConfig config) {
        this.key = loadKey(config);
        this.connection = open(config);
        init();
    }

    public synchronized void put(String connector, String accessToken, String refreshToken, Instant expiresAt) {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO oauth_tokens(connector, access_token, refresh_token, expires_at) VALUES (?,?,?,?) "
                        + "ON CONFLICT(connector) DO UPDATE SET access_token=excluded.access_token, refresh_token=excluded.refresh_token, expires_at=excluded.expires_at")) {
            ps.setString(1, connector);
            ps.setString(2, encrypt(accessToken));
            ps.setString(3, encrypt(refreshToken));
            ps.setString(4, expiresAt == null ? "" : expiresAt.toString());
            ps.executeUpdate();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to store OAuth tokens", e);
        }
    }

    public synchronized Optional<StoredToken> get(String connector) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT access_token, refresh_token, expires_at FROM oauth_tokens WHERE connector=?")) {
            ps.setString(1, connector);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                Instant expires = rs.getString("expires_at") == null || rs.getString("expires_at").isBlank()
                        ? null : Instant.parse(rs.getString("expires_at"));
                return Optional.of(new StoredToken(decrypt(rs.getString("access_token")), decrypt(rs.getString("refresh_token")), expires));
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read OAuth tokens", e);
        }
    }

    String encrypt(String plain) {
        if (plain == null) {
            return "";
        }
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buf = ByteBuffer.allocate(iv.length + encrypted.length);
            buf.put(iv);
            buf.put(encrypted);
            return Base64.getEncoder().encodeToString(buf.array());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to encrypt token", e);
        }
    }

    String decrypt(String packed) {
        if (packed == null || packed.isBlank()) {
            return "";
        }
        try {
            byte[] raw = Base64.getDecoder().decode(packed);
            byte[] iv = new byte[12];
            System.arraycopy(raw, 0, iv, 0, 12);
            byte[] encrypted = new byte[raw.length - 12];
            System.arraycopy(raw, 12, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to decrypt token", e);
        }
    }

    private SecretKey loadKey(AppConfig config) {
        try {
            if (AppConfig.notBlank(config.security.oauth.tokenKey)) {
                byte[] raw = decodeKey(config.security.oauth.tokenKey);
                return new SecretKeySpec(raw, "AES");
            }
            Path path = config.dataDir.resolve("token.key");
            Files.createDirectories(config.dataDir);
            if (Files.exists(path)) {
                return new SecretKeySpec(decodeKey(Files.readString(path).trim()), "AES");
            }
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            SecretKey generated = generator.generateKey();
            Files.writeString(path, Base64.getEncoder().encodeToString(generated.getEncoded()));
            try {
                Files.setPosixFilePermissions(path, EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
            } catch (Exception ignored) {
            }
            return generated;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load token encryption key", e);
        }
    }

    private static byte[] decodeKey(String value) {
        try {
            byte[] decoded = Base64.getDecoder().decode(value);
            if (decoded.length == 16 || decoded.length == 24 || decoded.length == 32) {
                return decoded;
            }
        } catch (IllegalArgumentException ignored) {
        }
        byte[] raw = value.getBytes(StandardCharsets.UTF_8);
        byte[] key = new byte[32];
        System.arraycopy(raw, 0, key, 0, Math.min(raw.length, 32));
        return key;
    }

    private Connection open(AppConfig config) {
        try {
            Path path = Path.of(config.security.oauth.store);
            if (!path.isAbsolute()) {
                path = config.dataDir.resolve(path.getFileName() == null ? "oauth.sqlite" : path.getFileName().toString());
            }
            if (path.getParent() != null) {
                Files.createDirectories(path.getParent());
            }
            return DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to open OAuth token store", e);
        }
    }

    private void init() {
        try (Statement st = connection.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS oauth_tokens (
                      connector TEXT PRIMARY KEY,
                      access_token TEXT NOT NULL,
                      refresh_token TEXT NOT NULL,
                      expires_at TEXT NOT NULL
                    )
                    """);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to initialise OAuth token store", e);
        }
    }

    @Override
    public void close() {
        try {
            connection.close();
        } catch (Exception ignored) {
        }
    }

    public record StoredToken(String accessToken, String refreshToken, Instant expiresAt) {
        public boolean expired() {
            return expiresAt != null && Instant.now().isAfter(expiresAt.minusSeconds(60));
        }
    }
}
