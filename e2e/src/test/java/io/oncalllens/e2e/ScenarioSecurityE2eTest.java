package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("scenario")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ScenarioSecurityE2eTest {
    private ScenarioWorld world;
    private KeyPair pair;
    private Process server;
    private int port;

    @BeforeAll
    void start() throws Exception {
        world = new ScenarioWorld();
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        pair = generator.generateKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) pair.getPublic();
        world.admin.stubGet("/jwks", 200, """
                {"keys":[{"kty":"RSA","kid":"scenario","alg":"RS256","n":"%s","e":"%s"}]}
                """.formatted(b64(publicKey.getModulus().toByteArray()), b64(publicKey.getPublicExponent().toByteArray())));
        Path data = E2eSupport.work("scenario-security");
        Path kb = data.resolve("kb");
        Files.createDirectories(kb);
        Files.writeString(kb.resolve("sre.md"), """
                ---
                allowedTeams: [sre]
                ---
                # SRE only
                unique-sre-secret-token
                """);
        Files.writeString(kb.resolve("shared.md"), "# Shared\nshared-runbook-token\n");
        port = E2eSupport.freePort();
        Path config = E2eSupport.write(data, "http.yaml", """
                demo: true
                writesEnabled: false
                transport: http
                dataDir: %s
                http:
                  host: 127.0.0.1
                  port: %d
                kb:
                  paths: [%s]
                  embeddingProvider: hash
                  ingestOnStart: true
                security:
                  oidc:
                    enabled: true
                    issuer: https://idp.scenario.test
                    audience: oncall-lens
                    jwksUri: %s/jwks
                    groupsClaim: groups
                    teamMapping:
                      sre: sre
                      payments: payments
                  kb:
                    enforce: true
                  pii:
                    enabled: true
                """.formatted(data.toAbsolutePath(), port, kb.toAbsolutePath(), world.wiremockUrl()));
        server = McpSupport.startHttp(config, port);
    }

    @AfterAll
    void stop() {
        McpSupport.stop(server);
        if (world != null) {
            world.close();
        }
    }

    @Test
    void algNoneHs256WrongKidAndExpiredTokensAreRejected() throws Exception {
        assertEquals(401, post(jwt("none", "scenario", Instant.now().plusSeconds(600), "sre")));
        assertEquals(401, post(jwt("HS256", "scenario", Instant.now().plusSeconds(600), "sre")));
        assertEquals(401, post(signed("other-kid", Instant.now().plusSeconds(600), "sre")));
        assertEquals(401, post(signed("scenario", Instant.now().minusSeconds(30), "sre")));
    }

    @Test
    void aclHidesSreSnippetsFromPaymentsSearchAndReport() throws Exception {
        String sre = signed("scenario", Instant.now().plusSeconds(600), "sre");
        String payments = signed("scenario", Instant.now().plusSeconds(600), "payments");
        McpSyncClient sreClient = McpSupport.http(port, sre);
        McpSyncClient payClient = McpSupport.http(port, payments);
        try {
            String visible = McpSupport.call(sreClient, "kb_search", Map.of("query", "unique-sre-secret-token", "limit", 5));
            assertTrue(visible.contains("unique-sre-secret-token"), visible);
            String hidden = McpSupport.call(payClient, "kb_search", Map.of("query", "unique-sre-secret-token", "limit", 5));
            assertFalse(hidden.contains("SRE only"), hidden);
            assertFalse(hidden.contains("sre.md"), hidden);
            String report = McpSupport.call(payClient, "generate_incident_report", Map.of(
                    "incidentId", "INC-4821", "service", "checkout-api", "windowMinutes", 120, "format", "json"));
            assertFalse(report.contains("SRE only"), report);
            assertFalse(report.contains("unique-sre-secret-token") && report.contains("sre.md"), report);
        } finally {
            McpSupport.close(sreClient);
            McpSupport.close(payClient);
        }
    }

    private int post(String token) {
        return HttpJson.status("POST", "http://127.0.0.1:" + port + "/mcp",
                Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json",
                        "Accept", "application/json, text/event-stream"),
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"scenario\",\"version\":\"0\"}}}");
    }

    private String signed(String kid, Instant exp, String group) throws Exception {
        String header = b64Url(("{\"alg\":\"RS256\",\"kid\":\"" + kid + "\"}").getBytes(StandardCharsets.UTF_8));
        String payload = b64Url(payload(exp, group).getBytes(StandardCharsets.UTF_8));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(pair.getPrivate());
        signature.update((header + "." + payload).getBytes(StandardCharsets.US_ASCII));
        return header + "." + payload + "." + b64Url(signature.sign());
    }

    private String jwt(String alg, String kid, Instant exp, String group) {
        String header = b64Url(("{\"alg\":\"" + alg + "\",\"kid\":\"" + kid + "\"}").getBytes(StandardCharsets.UTF_8));
        String payload = b64Url(payload(exp, group).getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".sig";
    }

    private static String payload(Instant exp, String group) {
        return "{\"iss\":\"https://idp.scenario.test\",\"aud\":\"oncall-lens\",\"sub\":\"u1\",\"preferred_username\":\"alex\","
                + "\"exp\":" + exp.getEpochSecond() + ",\"groups\":[\"" + group + "\"]}";
    }

    private static String b64(byte[] raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(strip(raw));
    }

    private static String b64Url(byte[] raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private static byte[] strip(byte[] raw) {
        if (raw.length > 1 && raw[0] == 0) {
            byte[] out = new byte[raw.length - 1];
            System.arraycopy(raw, 1, out, 0, out.length);
            return out;
        }
        return raw;
    }
}
