package io.oncalllens.security;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OidcVerifierTest {
    @Test
    void validatesJwtAgainstLocalJwksAndMapsTeams() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) pair.getPublic();
        String jwks = """
                {"keys":[{"kty":"RSA","kid":"test","alg":"RS256","use":"sig","n":"%s","e":"%s"}]}
                """.formatted(b64(publicKey.getModulus().toByteArray()), b64(publicKey.getPublicExponent().toByteArray()));
        FixtureTransport transport = new FixtureTransport().onBody("GET", "/jwks", jwks);
        AppConfig.Oidc oidc = new AppConfig.Oidc();
        oidc.enabled = true;
        oidc.issuer = "https://idp.examplecorp.com";
        oidc.audience = "oncall-lens";
        oidc.jwksUri = "https://idp.examplecorp.com/jwks";
        oidc.teamMapping.put("sre-admins", "sre");
        OidcVerifier verifier = new OidcVerifier(oidc, new JsonHttp(transport, new SecretRedactor()));

        String jwt = jwt(pair, "https://idp.examplecorp.com", "oncall-lens", "alex", "sre-admins",
                Instant.now().plusSeconds(600).getEpochSecond());
        Principal principal = verifier.verify("Bearer " + jwt);
        assertEquals("alex", principal.subject());
        assertTrue(principal.teams().contains("sre"));

        String expired = jwt(pair, "https://idp.examplecorp.com", "oncall-lens", "alex", "sre-admins",
                Instant.now().minusSeconds(30).getEpochSecond());
        assertThrows(SecurityException.class, () -> verifier.verify(expired));
    }

    private static String jwt(KeyPair pair, String issuer, String audience, String subject, String group, long exp)
            throws Exception {
        String header = b64Url("{\"alg\":\"RS256\",\"kid\":\"test\"}".getBytes(StandardCharsets.UTF_8));
        String payload = b64Url(("{\"iss\":\"" + issuer + "\",\"aud\":\"" + audience + "\",\"sub\":\"" + subject
                + "\",\"preferred_username\":\"" + subject + "\",\"groups\":[\"" + group + "\"],\"exp\":" + exp + "}")
                .getBytes(StandardCharsets.UTF_8));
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
