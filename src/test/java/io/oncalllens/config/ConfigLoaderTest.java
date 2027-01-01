package io.oncalllens.config;

import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigLoaderTest {
    @TempDir
    Path temp;

    @Test
    void loadsYamlAndDemoFlag() throws Exception {
        Path yaml = temp.resolve("oncall-lens.yaml");
        Files.writeString(yaml, """
                demo: false
                writesEnabled: false
                transport: stdio
                http:
                  host: 127.0.0.1
                  port: 9090
                pagerduty:
                  apiToken: yaml-token
                kb:
                  embeddingProvider: hash
                  paths:
                    - demo/kb
                """);
        AppConfig config = ConfigLoader.load(yaml, true, new SecretRedactor());
        assertTrue(config.demo);
        assertEquals(9090, config.httpPort);
        assertEquals("yaml-token", config.pagerduty.apiToken);
        assertEquals("hash", config.kb.embeddingProvider);
        assertFalse(config.writesEnabled);
    }
}
