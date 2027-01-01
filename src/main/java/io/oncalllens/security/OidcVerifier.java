package io.oncalllens.security;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.RSAPublicKeySpec;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class OidcVerifier {
    private final AppConfig.Oidc config;
    private final JsonHttp http;
    private final Map<String, PublicKey> keys = new ConcurrentHashMap<>();
    private volatile Instant keysFetchedAt = Instant.EPOCH;
    private volatile String jwksUri;

    public OidcVerifier(AppConfig.Oidc config, JsonHttp http) {
        this.config = config;
        this.http = http;
        this.jwksUri = config.jwksUri;
    }

    public boolean enabled() {
        return config.enabled && AppConfig.notBlank(config.issuer);
    }

    public Principal verify(String bearerToken) {
        if (bearerToken == null || bearerToken.isBlank()) {
            throw new SecurityException("Missing bearer token");
        }
        String token = bearerToken.startsWith("Bearer ") ? bearerToken.substring(7).trim() : bearerToken.trim();
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            throw new SecurityException("JWT must have three parts");
        }
        JsonNode header;
        JsonNode payload;
        try {
            header = Jsons.parse(new String(b64(parts[0]), StandardCharsets.UTF_8));
            payload = Jsons.parse(new String(b64(parts[1]), StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new SecurityException("JWT is malformed");
        }
        String alg = Jsons.text(header, "alg");
        if (!"RS256".equals(alg)) {
            throw new SecurityException("Only RS256 JWTs are supported");
        }
        String issuer = Jsons.text(payload, "iss");
        if (AppConfig.notBlank(config.issuer) && !trimSlash(config.issuer).equals(trimSlash(issuer))) {
            throw new SecurityException("JWT issuer mismatch");
        }
        if (AppConfig.notBlank(config.audience) && !audienceMatches(payload, config.audience)) {
            throw new SecurityException("JWT audience mismatch");
        }
        long now = Instant.now().getEpochSecond();
        if (payload.has("exp") && payload.get("exp").asLong() < now) {
            throw new SecurityException("JWT is expired");
        }
        if (payload.has("nbf") && payload.get("nbf").asLong() > now + 30) {
            throw new SecurityException("JWT is not yet valid");
        }
        String kid = Jsons.text(header, "kid");
        PublicKey key = key(kid);
        if (!verifySignature(parts[0] + "." + parts[1], parts[2], key)) {
            throw new SecurityException("JWT signature is invalid");
        }
        String subject = Jsons.text(payload, "sub");
        String username = ChangeSafe.first(Jsons.text(payload, "preferred_username"), Jsons.text(payload, "email"), subject);
        List<String> groups = groups(payload);
        Set<String> teams = new LinkedHashSet<>();
        boolean admin = false;
        for (String group : groups) {
            String mapped = config.teamMapping.getOrDefault(group, group);
            teams.add(mapped);
            if (config.adminGroups.contains(group) || config.adminGroups.contains(mapped)) {
                admin = true;
            }
        }
        return new Principal(subject, username, groups, teams, admin, false);
    }

    private PublicKey key(String kid) {
        refreshKeys(false);
        PublicKey key = kid == null || kid.isBlank() ? keys.values().stream().findFirst().orElse(null) : keys.get(kid);
        if (key == null) {
            refreshKeys(true);
            key = kid == null || kid.isBlank() ? keys.values().stream().findFirst().orElse(null) : keys.get(kid);
        }
        if (key == null) {
            throw new SecurityException("No JWKS key matched the token");
        }
        return key;
    }

    private synchronized void refreshKeys(boolean force) {
        if (!force && Instant.now().isBefore(keysFetchedAt.plusSeconds(600)) && !keys.isEmpty()) {
            return;
        }
        String uri = jwksUri;
        try {
            if (!AppConfig.notBlank(uri)) {
                JsonNode discovery = http.get(trimSlash(config.issuer) + "/.well-known/openid-configuration", Map.of());
                uri = Jsons.text(discovery, "jwks_uri");
                jwksUri = uri;
            }
            if (!AppConfig.notBlank(uri)) {
                throw new SecurityException("OIDC JWKS URI is not configured");
            }
            JsonNode jwks = http.get(uri, Map.of());
            loadKeys(jwks);
        } catch (SecurityException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new SecurityException("OIDC key lookup failed");
        }
        keysFetchedAt = Instant.now();
    }

    private void loadKeys(JsonNode jwks) {
        keys.clear();
        for (JsonNode jwk : Jsons.array(jwks, "keys")) {
            if (!"RSA".equals(Jsons.text(jwk, "kty"))) {
                continue;
            }
            String kid = Jsons.text(jwk, "kid");
            keys.put(kid.isBlank() ? "default" : kid, rsa(Jsons.text(jwk, "n"), Jsons.text(jwk, "e")));
        }
        keysFetchedAt = Instant.now();
    }

    static PublicKey rsa(String n, String e) {
        try {
            RSAPublicKeySpec spec = new RSAPublicKeySpec(new BigInteger(1, b64(n)), new BigInteger(1, b64(e)));
            return KeyFactory.getInstance("RSA").generatePublic(spec);
        } catch (Exception ex) {
            throw new SecurityException("Invalid JWKS RSA key", ex);
        }
    }

    static boolean verifySignature(String signingInput, String signature, PublicKey key) {
        try {
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(key);
            verifier.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            return verifier.verify(b64(signature));
        } catch (Exception e) {
            return false;
        }
    }

    static byte[] b64(String value) {
        return Base64.getUrlDecoder().decode(pad(value));
    }

    private static String pad(String value) {
        int mod = value.length() % 4;
        return mod == 0 ? value : value + "====".substring(mod);
    }

    private List<String> groups(JsonNode payload) {
        List<String> groups = new ArrayList<>();
        String claim = AppConfig.notBlank(config.groupsClaim) ? config.groupsClaim : "groups";
        collect(payload.get(claim), groups);
        if (groups.isEmpty()) {
            collect(payload.get("groups"), groups);
            collect(payload.get("roles"), groups);
        }
        return groups;
    }

    private static void collect(JsonNode node, List<String> groups) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return;
        }
        if (node.isArray()) {
            node.forEach(item -> groups.add(item.asString("")));
        } else {
            for (String part : node.asString("").split("[, ]+")) {
                if (!part.isBlank()) {
                    groups.add(part);
                }
            }
        }
    }

    private static boolean audienceMatches(JsonNode payload, String audience) {
        JsonNode aud = payload.get("aud");
        if (aud == null) {
            return false;
        }
        if (aud.isArray()) {
            for (JsonNode item : aud) {
                if (audience.equals(item.asString(""))) {
                    return true;
                }
            }
            return false;
        }
        return audience.equals(aud.asString(""));
    }

    private static String trimSlash(String value) {
        if (value == null) {
            return "";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static final class ChangeSafe {
        static String first(String... values) {
            for (String value : values) {
                if (value != null && !value.isBlank()) {
                    return value;
                }
            }
            return "";
        }
    }
}
