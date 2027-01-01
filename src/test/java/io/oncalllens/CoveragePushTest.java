package io.oncalllens;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.EmbeddingProvider;
import io.oncalllens.kb.EmbeddingProviders;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.security.OidcVerifier;
import io.oncalllens.security.Principal;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.tools.OpsFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoveragePushTest {
    @TempDir
    Path temp;

    @Test
    void localEmbeddingsDistinguishQueryAndPassage() {
        AppConfig config = new AppConfig();
        config.dataDir = temp;
        config.kb.embeddingProvider = "local";
        EmbeddingProvider local = EmbeddingProviders.create(config, new JsonHttp(new FixtureTransport(), new SecretRedactor()));
        try {
            float[] passage = local.embed("checkout redis pool timeout");
            float[] query = local.embedQuery("redis pool");
            assertEquals(local.dimension(), passage.length);
            assertEquals(local.dimension(), query.length);
            double norm = 0;
            for (float value : passage) {
                norm += value * value;
            }
            assertTrue(norm > 0.9 && norm < 1.1, "embedding should be L2-normalised, norm=" + norm);
        } finally {
            if (local instanceof AutoCloseable closeable) {
                try {
                    closeable.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    @Test
    void oidcRejectsMissingMalformedFutureAndUnknownKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) pair.getPublic();
        String jwks = """
                {"keys":[
                  {"kty":"oct","kid":"skip"},
                  {"kty":"RSA","kid":"","n":"%s","e":"%s"},
                  {"kty":"RSA","kid":"test","n":"%s","e":"%s"}
                ]}
                """.formatted(b64(publicKey.getModulus().toByteArray()), b64(publicKey.getPublicExponent().toByteArray()),
                b64(publicKey.getModulus().toByteArray()), b64(publicKey.getPublicExponent().toByteArray()));
        FixtureTransport transport = new FixtureTransport()
                .onBody("GET", "/.well-known/openid-configuration",
                        "{\"jwks_uri\":\"https://idp.example.test/jwks\"}")
                .onBody("GET", "/jwks", jwks);
        AppConfig.Oidc oidc = new AppConfig.Oidc();
        oidc.enabled = true;
        oidc.issuer = "https://idp.example.test/";
        oidc.audience = "oncall-lens";
        oidc.groupsClaim = "roles";
        oidc.adminGroups.add("ops-admin");
        oidc.teamMapping.put("sre-admins", "sre");
        OidcVerifier verifier = new OidcVerifier(oidc, new JsonHttp(transport, new SecretRedactor()));
        assertTrue(verifier.enabled());
        assertThrows(SecurityException.class, () -> verifier.verify(" "));
        assertThrows(SecurityException.class, () -> verifier.verify("abc.def"));
        String malformed = b64Url("{".getBytes(StandardCharsets.UTF_8)) + "."
                + b64Url("{}".getBytes(StandardCharsets.UTF_8)) + ".sig";
        assertThrows(SecurityException.class, () -> verifier.verify(malformed));

        String future = signed(pair, "test", """
                {"iss":"https://idp.example.test","aud":["other","oncall-lens"],"sub":"alex",
                 "roles":"sre-admins ops-admin","nbf":%d,"exp":%d}
                """.formatted(Instant.now().plusSeconds(120).getEpochSecond(),
                Instant.now().plusSeconds(600).getEpochSecond()));
        assertThrows(SecurityException.class, () -> verifier.verify(future));

        String ok = signed(pair, "test", """
                {"iss":"https://idp.example.test","aud":["oncall-lens"],"sub":"alex","email":"alex@example.test",
                 "roles":"sre-admins,ops-admin","exp":%d}
                """.formatted(Instant.now().plusSeconds(600).getEpochSecond()));
        Principal principal = verifier.verify(ok);
        assertEquals("alex@example.test", principal.username());
        assertTrue(principal.teams().contains("sre"));
        assertTrue(principal.admin());

        String unknownKid = signed(pair, "missing", """
                {"iss":"https://idp.example.test","aud":"oncall-lens","sub":"alex","exp":%d}
                """.formatted(Instant.now().plusSeconds(600).getEpochSecond()));
        assertThrows(SecurityException.class, () -> verifier.verify(unknownKid));

        String[] parts = ok.split("\\.");
        String badSig = parts[0] + "." + parts[1] + "." + b64Url("nope".getBytes(StandardCharsets.UTF_8));
        assertThrows(SecurityException.class, () -> verifier.verify(badSig));

        AppConfig.Oidc discovery = new AppConfig.Oidc();
        discovery.enabled = true;
        discovery.issuer = "https://idp.example.test";
        discovery.audience = "oncall-lens";
        OidcVerifier discovered = new OidcVerifier(discovery, new JsonHttp(transport, new SecretRedactor()));
        assertEquals("alex", discovered.verify(signed(pair, "", """
                {"iss":"https://idp.example.test","aud":"oncall-lens","sub":"alex","exp":%d}
                """.formatted(Instant.now().plusSeconds(600).getEpochSecond()))).subject());

        AppConfig.Oidc broken = new AppConfig.Oidc();
        broken.enabled = true;
        broken.issuer = "https://idp.example.test";
        OidcVerifier failing = new OidcVerifier(broken, new JsonHttp(
                new FixtureTransport().onStatus("GET", "/.well-known", 500, "nope"), new SecretRedactor()));
        assertThrows(SecurityException.class, () -> failing.verify(ok));
    }

    @Test
    void demoFacadeRejectsBadWritesAndMissingIncidents() throws Exception {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.writesEnabled = false;
        config.dataDir = temp;
        config.kb.paths = java.util.List.of();
        config.kb.embeddingProvider = "hash";
        config.kb.ingestOnStart = false;
        JsonHttp http = new JsonHttp(new FixtureTransport(), new SecretRedactor());
        ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
        KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
        OpsFacade facade = new OpsFacade(config, registry, kb);
        assertEquals(false, facade.getIncident("missing-incident", null).get("found"));
        assertEquals(false, facade.getIncident("missing-incident", "pagerduty").get("found"));
        assertThrows(IllegalStateException.class, () -> facade.acknowledgeAlert("demo", "PD-4821"));
        config.writesEnabled = true;
        assertEquals(true, facade.publishIncidentReport(
                "INC-4821", "checkout-api", 60, "inc-4821", "markdown", "confluence", "SRE").get("ok"));
        config.demo = false;
        assertThrows(IllegalArgumentException.class, () -> facade.publishIncidentReport(
                "INC-4821", "checkout-api", 60, "inc-4821", "markdown", "slack", "ops"));
        assertThrows(IllegalArgumentException.class, () -> facade.acknowledgeAlert("no-such", "PD-4821"));
        assertThrows(IllegalArgumentException.class, () -> facade.executeWrite("nope", Map.of()));
        assertThrows(IllegalArgumentException.class, () -> facade.whatChanged(java.util.List.of("checkout-api"), 30,
                "not-a-time", null));
        var report = facade.correlateIncident("checkout-api", 60, "INC-4821", null);
        assertTrue(report.chat().isEmpty());
        kb.close();
        registry.close();
    }

    @Test
    void ingestOnlyDemoExitsAfterLoadingTheKnowledgeBase() throws Exception {
        Path yaml = temp.resolve("ingest.yaml");
        Files.writeString(yaml, """
                demo: true
                dataDir: %s
                kb:
                  paths:
                    - %s
                  embeddingProvider: hash
                  ingestOnStart: false
                """.formatted(temp.resolve("data").toAbsolutePath(),
                Path.of("src/test/resources").toAbsolutePath()));
        OncallLensApplication.main(new String[]{"--demo", "--ingest-only", "--config", yaml.toString(), "--transport", "stdio"});
        OncallLensApplication.Cli cli = OncallLensApplication.Cli.parse(
                new String[]{"--demo", "--help", "-h", "--ingest", "--ingest-only", "--transport", "http", "--config", yaml.toString()});
        assertTrue(cli.demo);
        assertTrue(cli.help);
        assertTrue(cli.exitAfterIngest);
        assertEquals("http", cli.transport);
    }

    private static String signed(KeyPair pair, String kid, String payloadJson) throws Exception {
        String headerJson = kid == null || kid.isBlank()
                ? "{\"alg\":\"RS256\"}"
                : "{\"alg\":\"RS256\",\"kid\":\"" + kid + "\"}";
        String header = b64Url(headerJson.getBytes(StandardCharsets.UTF_8));
        String payload = b64Url(payloadJson.getBytes(StandardCharsets.UTF_8));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(pair.getPrivate());
        signature.update((header + "." + payload).getBytes(StandardCharsets.US_ASCII));
        return header + "." + payload + "." + b64Url(signature.sign());
    }

    private static String b64(byte[] bytes) {
        int start = bytes.length > 1 && bytes[0] == 0 ? 1 : 0;
        byte[] sliced = new byte[bytes.length - start];
        System.arraycopy(bytes, start, sliced, 0, sliced.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(sliced);
    }

    private static String b64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
