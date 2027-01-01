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
                  storage: postgres
                  postgres:
                    url: jdbc:postgresql://localhost:5432/oncalllens
                    user: oncalllens
                  paths:
                    - demo/kb
                servicenow:
                  instance: lumencart
                  token: sn-yaml-token
                metrics:
                  sources:
                    - name: prod-mimir
                      type: mimir
                      url: https://metrics.examplecorp.com
                      tenant: team-a
                report:
                  templatesDir: /tmp/report-templates
                  defaultFormat: json
                """);
        AppConfig config = ConfigLoader.load(yaml, true, new SecretRedactor());
        assertTrue(config.demo);
        assertEquals(9090, config.httpPort);
        assertEquals("yaml-token", config.pagerduty.apiToken);
        assertEquals("hash", config.kb.embeddingProvider);
        assertEquals("postgres", config.kb.storage);
        assertEquals("jdbc:postgresql://localhost:5432/oncalllens", config.kb.postgresUrl);
        assertEquals("https://lumencart.service-now.com", config.servicenow.resolvedUrl());
        assertTrue(config.servicenow.enabled());
        assertFalse(config.writesEnabled);
        assertEquals(1, config.metricsSources.size());
        assertEquals("prod-mimir", config.metricsSources.getFirst().name);
        assertEquals("mimir", config.metricsSources.getFirst().type);
        assertEquals("/tmp/report-templates", config.report.templatesDir);
        assertEquals("json", config.report.defaultFormat);
    }
}
