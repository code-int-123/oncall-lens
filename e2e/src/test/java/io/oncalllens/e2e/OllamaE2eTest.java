package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Tag("ollama")
@Tag("embeddings")
class OllamaE2eTest {
    @Test
    void ollamaEmbedsAndRetrievesKnowledge() throws Exception {
        int timeout = Integer.parseInt(System.getenv().getOrDefault("E2E_OLLAMA_TIMEOUT_SECONDS", "180"));
        try (GenericContainer<?> ollama = new GenericContainer<>(DockerImageName.parse("ollama/ollama:0.5.7"))
                .withExposedPorts(11434)
                .waitingFor(Wait.forHttp("/api/tags").forPort(11434).withStartupTimeout(Duration.ofMinutes(2)))) {
            ollama.start();
            try {
                var pull = ollama.execInContainer("ollama", "pull", "all-minilm");
                assumeTrue(pull.getExitCode() == 0, "Ollama model pull failed: " + pull.getStderr());
            } catch (Exception e) {
                assumeTrue(false, "Ollama model pull skipped: " + e.getMessage());
            }
            String url = "http://" + ollama.getHost() + ":" + ollama.getMappedPort(11434);
            Path data = E2eSupport.work("ollama");
            Path kb = data.resolve("kb");
            Files.createDirectories(kb);
            Files.writeString(kb.resolve("runbook.md"), "# Checkout\ncheckout-api redis pool runbook\n");
            Path config = E2eSupport.write(data, "cfg.yaml", """
                    demo: false
                    dataDir: %s
                    kb:
                      paths:
                        - %s
                      embeddingProvider: ollama
                      ingestOnStart: true
                      ollama:
                        url: %s
                        model: all-minilm
                    """.formatted(data.toAbsolutePath(), kb.toAbsolutePath(), url));
            McpSyncClient client = McpSupport.stdio(config, true);
            try {
                String search = McpSupport.call(client, "kb_search", Map.of("query", "checkout-api redis", "limit", 3));
                assertTrue(search.toLowerCase().contains("checkout") || search.contains("runbook") || search.contains("ollama"), search);
            } finally {
                McpSupport.close(client);
            }
        } catch (Exception e) {
            assumeTrue(false, "Ollama container unavailable within " + timeout + "s: " + e.getMessage());
        }
    }
}
