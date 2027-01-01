package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.testcontainers.utility.DockerImageName;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("embeddings")
@Tag("wiremock")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EmbeddingWireMockE2eTest {
    private WireMockContainer wiremock;
    private WireMockAdmin admin;

    @BeforeAll
    void start() {
        wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"));
        wiremock.start();
        admin = new WireMockAdmin(wiremock.getBaseUrl());
    }

    @AfterAll
    void stop() {
        if (wiremock != null) {
            wiremock.stop();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "openai,/v1/embeddings,openai",
            "azure,/openai/deployments/.*/embeddings.*,azure",
            "ollama,/api/embed,ollama",
            "gemini,/v1beta/models/.*batchEmbedContents.*,gemini",
            "vertex,/v1/projects/.*/models/.*:predict,vertex",
            "bedrock,/model/.*/invoke,bedrock",
            "cohere,/v2/embed,cohere",
            "voyage,/v1/embeddings,voyage",
            "mistral,/v1/embeddings,mistral",
            "jina,/v1/embeddings,jina"
    })
    void embeddingHttpContract(String provider, String path, String needle) throws Exception {
        admin.reset();
        stubProvider(provider);
        Path data = E2eSupport.work("embed-" + provider);
        Path kb = data.resolve("kb");
        Files.createDirectories(kb);
        Files.writeString(kb.resolve("runbook.md"), "# Checkout\ncheckout-api redis pool latency runbook\n");
        Path config = E2eSupport.write(data, "cfg.yaml", embeddingYaml(provider, data, kb));
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            String ingest = McpSupport.call(client, "kb_ingest", java.util.Map.of());
            assertTrue(ingest.contains(needle) || ingest.contains("chunk"), provider + " ingest: " + ingest);
            String search = McpSupport.call(client, "kb_search", java.util.Map.of("query", "checkout-api redis", "limit", 3));
            assertTrue(search.toLowerCase().contains("checkout") || search.contains("runbook"), provider + " search: " + search);
            assertTrue(admin.count("POST", path) >= 1 || admin.requests().contains(path.replace(".*", "")),
                    provider + " did not call " + path + " requests=" + admin.requests());
        } finally {
            McpSupport.close(client);
        }
    }

    private void stubProvider(String provider) {
        String openAi = "{\"data\":[{\"index\":0,\"embedding\":[0.11,0.22,0.33,0.44]}]}";
        String body = switch (provider) {
            case "ollama" -> "{\"embeddings\":[[0.10,0.20,0.30,0.40]]}";
            case "gemini" -> "{\"embeddings\":[{\"values\":[0.12,0.13,0.14,0.15]}]}";
            case "vertex" -> "{\"predictions\":[{\"embeddings\":{\"values\":[0.31,0.32,0.33,0.34]}}]}";
            case "cohere" -> "{\"embeddings\":{\"float\":[[0.51,0.52,0.53,0.54]]}}";
            case "bedrock" -> "{\"embedding\":[0.01,0.02,0.03,0.04]}";
            default -> openAi;
        };
        admin.stubAny("POST", ".*", 200, body);
    }

    private String embeddingYaml(String provider, Path data, Path kb) {
        String wm = wiremock.getBaseUrl();
        String kbBlock = switch (provider) {
            case "openai" -> """
                  embeddingProvider: openai
                  embeddingBatchSize: 1
                  openai:
                    baseUrl: %s/v1
                    apiKey: openai-e2e
                """.formatted(wm);
            case "azure" -> """
                  embeddingProvider: azure
                  embeddingBatchSize: 1
                  azureOpenai:
                    endpoint: %s
                    deployment: embed
                    apiKey: azure-e2e
                """.formatted(wm);
            case "ollama" -> """
                  embeddingProvider: ollama
                  embeddingBatchSize: 1
                  ollama:
                    url: %s
                    model: all-minilm
                """.formatted(wm);
            case "gemini" -> """
                  embeddingProvider: gemini
                  embeddingBatchSize: 1
                  gemini:
                    apiKey: gemini-e2e
                    baseUrl: %s
                """.formatted(wm);
            case "vertex" -> """
                  embeddingProvider: vertex
                  embeddingBatchSize: 1
                  vertex:
                    project: lumencart
                    location: us-central1
                    accessToken: vertex-e2e
                    baseUrl: %s
                """.formatted(wm);
            case "bedrock" -> """
                  embeddingProvider: bedrock
                  embeddingBatchSize: 1
                  bedrock:
                    region: us-east-1
                    accessKey: AKIAE2E
                    secretKey: bedrock-secret
                    endpoint: %s
                """.formatted(wm);
            case "cohere" -> """
                  embeddingProvider: cohere
                  embeddingBatchSize: 1
                  cohere:
                    apiKey: cohere-e2e
                    baseUrl: %s
                """.formatted(wm);
            case "voyage" -> """
                  embeddingProvider: voyage
                  embeddingBatchSize: 1
                  voyage:
                    apiKey: voyage-e2e
                    baseUrl: %s/v1
                """.formatted(wm);
            case "mistral" -> """
                  embeddingProvider: mistral
                  embeddingBatchSize: 1
                  mistral:
                    apiKey: mistral-e2e
                    baseUrl: %s/v1
                """.formatted(wm);
            default -> """
                  embeddingProvider: jina
                  embeddingBatchSize: 1
                  jina:
                    apiKey: jina-e2e
                    baseUrl: %s/v1
                """.formatted(wm);
        };
        return """
                demo: false
                dataDir: %s
                kb:
                  paths:
                    - %s
                  ingestOnStart: false
                  includeConfluence: false
                %s
                plugins:
                  directory: %s
                """.formatted(data.toAbsolutePath(), kb.toAbsolutePath(), kbBlock, data.resolve("no-plugins").toAbsolutePath());
    }
}
