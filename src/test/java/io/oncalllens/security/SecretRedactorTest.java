package io.oncalllens.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecretRedactorTest {
    @Test
    void redactsKnownSecretsAndPatterns() {
        SecretRedactor redactor = new SecretRedactor();
        redactor.remember("super-secret-token");
        String redacted = redactor.redact("Authorization: Bearer abc.def.ghi token=super-secret-token xoxb-123456-abcdef");
        assertFalse(redacted.contains("super-secret-token"));
        assertFalse(redacted.contains("abc.def.ghi"));
        assertFalse(redacted.contains("xoxb-123456-abcdef"));
        assertTrue(redacted.contains("***"));
    }
}
