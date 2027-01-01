package io.oncalllens.e2e;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("config")
class ConfigErrorE2eTest {
    @Test
    void invalidYamlFailsStartupWithAClearError() throws Exception {
        Path data = E2eSupport.work("cfg-invalid");
        Path config = E2eSupport.write(data, "bad.yaml", ":\n  - [\n");
        E2eSupport.Startup startup = E2eSupport.run(config, "--ingest-only");
        assertNotEquals(0, startup.exitCode(), startup.output());
        assertTrue(startup.output().toLowerCase().contains("invalid yaml")
                        || startup.output().toLowerCase().contains("yaml"),
                startup.output());
    }

    @Test
    void missingSecretsFailStartupWithAClearError() throws Exception {
        Path data = E2eSupport.work("cfg-secret");
        Path config = E2eSupport.write(data, "missing.yaml", """
                demo: false
                dataDir: %s
                grafana:
                  url: http://127.0.0.1:9
                  token: ""
                kb:
                  embeddingProvider: hash
                  ingestOnStart: false
                """.formatted(data.toAbsolutePath()));
        E2eSupport.Startup startup = E2eSupport.run(config, "--ingest-only");
        assertNotEquals(0, startup.exitCode(), startup.output());
        assertTrue(startup.output().toLowerCase().contains("grafana")
                        && startup.output().toLowerCase().contains("missing"),
                startup.output());
    }

    @Test
    void unknownConnectorFailsStartupWithAClearError() throws Exception {
        Path data = E2eSupport.work("cfg-unknown");
        Path config = E2eSupport.write(data, "unknown.yaml", """
                demo: false
                dataDir: %s
                connectors:
                  - not-a-real-connector
                kb:
                  embeddingProvider: hash
                  ingestOnStart: false
                """.formatted(data.toAbsolutePath()));
        E2eSupport.Startup startup = E2eSupport.run(config, "--ingest-only");
        assertNotEquals(0, startup.exitCode(), startup.output());
        assertTrue(startup.output().toLowerCase().contains("unknown connector"), startup.output());
    }
}
