package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.HttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmbeddingProviderTest {
    private final SecretRedactor redactor = new SecretRedactor();

    @TempDir
    Path temp;

    @Test
    void azureOpenAiUsesDeploymentUrlAndApiKey() {
        FixtureTransport transport = new FixtureTransport().on("POST", "/openai/deployments/", "/fixtures/openai-embeddings.json");
        AppConfig.Kb kb = kb();
        kb.azureOpenai.endpoint = "https://lumencart.openai.azure.com";
        kb.azureOpenai.deployment = "embed-prod";
        kb.azureOpenai.apiVersion = "2024-10-21";
        kb.azureOpenai.apiKey = "azure-key";
        AzureOpenAiEmbeddingProvider provider = new AzureOpenAiEmbeddingProvider(http(transport), kb);
        List<float[]> vectors = provider.embedBatch(List.of("redis pool", "checkout latency"));
        assertEquals(2, vectors.size());
        assertEquals(4, vectors.getFirst().length);
        assertTrue(transport.lastUrl().contains("/openai/deployments/embed-prod/embeddings?api-version=2024-10-21"));
        assertEquals("azure-key", transport.lastHeaders().get("api-key"));
    }

    @Test
    void azureOpenAiCanUseEntraToken() {
        FixtureTransport transport = new FixtureTransport().on("POST", "/embeddings", "/fixtures/openai-embeddings.json");
        AppConfig.Kb kb = kb();
        kb.azureOpenai.endpoint = "https://lumencart.openai.azure.com/";
        kb.azureOpenai.deployment = "embed-prod";
        kb.azureOpenai.entraToken = "entra-token";
        new AzureOpenAiEmbeddingProvider(http(transport), kb).embed("hello");
        assertEquals("Bearer entra-token", transport.lastHeaders().get("Authorization"));
    }

    @Test
    void ollamaUsesNativeEmbedApi() {
        FixtureTransport transport = new FixtureTransport().on("POST", "/api/embed", "/fixtures/ollama-embed.json");
        AppConfig.Kb kb = kb();
        kb.ollama.url = "http://127.0.0.1:11434";
        kb.ollama.model = "nomic-embed-text";
        OllamaEmbeddingProvider provider = new OllamaEmbeddingProvider(http(transport), kb);
        List<float[]> vectors = provider.embedBatch(List.of("a", "b"));
        assertEquals(3, vectors.getFirst().length);
        assertTrue(transport.lastUrl().endsWith("/api/embed"));
        assertTrue(transport.lastBody().contains("nomic-embed-text"));
    }

    @Test
    void bedrockTitanAndCohereAreSignedAndParsed() {
        FixtureTransport titanTransport = new FixtureTransport()
                .on("POST", "amazon.titan-embed-text-v2:0", "/fixtures/bedrock-titan.json");
        AppConfig.Kb titanKb = kb();
        titanKb.bedrock.region = "us-east-1";
        titanKb.bedrock.model = "amazon.titan-embed-text-v2:0";
        titanKb.bedrock.accessKey = "AKIAEXAMPLE";
        titanKb.bedrock.secretKey = "secret-example-key";
        BedrockEmbeddingProvider titan = new BedrockEmbeddingProvider(http(titanTransport), titanKb);
        assertEquals(5, titan.embed("redis timeout").length);
        assertTrue(titanTransport.lastHeaders().get("Authorization").startsWith("AWS4-HMAC-SHA256"));
        assertTrue(titanTransport.lastBody().contains("inputText"));

        FixtureTransport cohereTransport = new FixtureTransport()
                .on("POST", "cohere.embed-multilingual-v3", "/fixtures/bedrock-cohere.json");
        AppConfig.Kb cohereKb = kb();
        cohereKb.bedrock.model = "cohere.embed-multilingual-v3";
        cohereKb.bedrock.accessKey = "AKIAEXAMPLE";
        cohereKb.bedrock.secretKey = "secret-example-key";
        List<float[]> vectors = new BedrockEmbeddingProvider(http(cohereTransport), cohereKb)
                .embedBatch(List.of("a", "b"));
        assertEquals(2, vectors.size());
        assertTrue(cohereTransport.lastBody().contains("search_document"));
    }

    @Test
    void geminiAndVertexParseBatchResponses() {
        FixtureTransport geminiTransport = new FixtureTransport()
                .on("POST", "batchEmbedContents", "/fixtures/gemini-embed.json");
        AppConfig.Kb geminiKb = kb();
        geminiKb.gemini.apiKey = "gemini-key";
        geminiKb.gemini.model = "text-embedding-004";
        List<float[]> gemini = new GeminiEmbeddingProvider(http(geminiTransport), geminiKb, false)
                .embedBatch(List.of("a", "b"));
        assertEquals(2, gemini.size());
        assertTrue(geminiTransport.lastUrl().contains("text-embedding-004:batchEmbedContents"));

        FixtureTransport vertexTransport = new FixtureTransport().on("POST", ":predict", "/fixtures/vertex-embed.json");
        AppConfig.Kb vertexKb = kb();
        vertexKb.vertex.project = "lumencart";
        vertexKb.vertex.location = "us-central1";
        vertexKb.vertex.accessToken = "vertex-token";
        vertexKb.vertex.model = "text-embedding-005";
        List<float[]> vertex = new GeminiEmbeddingProvider(http(vertexTransport), vertexKb, true)
                .embedBatch(List.of("a", "b"));
        assertEquals(3, vertex.getFirst().length);
        assertEquals("Bearer vertex-token", vertexTransport.lastHeaders().get("Authorization"));
        assertTrue(vertexTransport.lastUrl().contains("/projects/lumencart/locations/us-central1/"));
    }

    @Test
    void cohereVoyageMistralAndJinaParseMockedResponses() {
        FixtureTransport cohereTransport = new FixtureTransport().on("POST", "api.cohere.com/v2/embed", "/fixtures/cohere-embed.json");
        AppConfig.Kb cohereKb = kb();
        cohereKb.cohere.apiKey = "cohere-key";
        assertEquals(2, new CohereEmbeddingProvider(http(cohereTransport), cohereKb).embedBatch(List.of("a", "b")).size());

        FixtureTransport openaiShape = new FixtureTransport().on("POST", "/embeddings", "/fixtures/openai-embeddings.json");
        EmbeddingHttp http = http(openaiShape);
        assertEquals(4, new OpenAiEmbeddingProvider(http, "https://api.voyageai.com/v1/embeddings",
                Map.of("Authorization", "Bearer voyage"), "voyage-3", "voyage", 16, Map.of(), 1024)
                .embedBatch(List.of("a", "b")).getFirst().length);
        assertEquals(4, new OpenAiEmbeddingProvider(http, "https://api.mistral.ai/v1/embeddings",
                Map.of("Authorization", "Bearer mistral"), "mistral-embed", "mistral", 16, Map.of(), 1024)
                .embed("doc").length);
        assertEquals(4, new OpenAiEmbeddingProvider(http, "https://api.jina.ai/v1/embeddings",
                Map.of("Authorization", "Bearer jina"), "jina-embeddings-v3", "jina", 16, Map.of(), 1024)
                .embed("doc").length);
    }

    @Test
    void retriesTransientEmbeddingFailures() {
        AtomicInteger calls = new AtomicInteger();
        HttpTransport transport = (method, url, headers, body) -> {
            if (calls.incrementAndGet() == 1) {
                return new HttpTransport.HttpResponse(429, "{\"error\":\"slow down\"}");
            }
            return new HttpTransport.HttpResponse(200, "{\"data\":[{\"index\":0,\"embedding\":[0.1,0.2]}]}");
        };
        EmbeddingHttp http = new EmbeddingHttp(transport, redactor, 3, 0);
        float[] vector = new OpenAiEmbeddingProvider(http, "https://api.openai.com/v1/embeddings",
                Map.of("Authorization", "Bearer test"), "text-embedding-3-small", "openai-compatible", 8, Map.of(), 2)
                .embed("retry");
        assertEquals(2, vector.length);
        assertEquals(2, calls.get());
    }

    @Test
    void sigV4ProducesStableAuthorizationHeader() {
        Map<String, String> signed = AwsSigV4.sign(
                "POST",
                java.net.URI.create("https://bedrock-runtime.us-east-1.amazonaws.com/model/amazon.titan-embed-text-v2:0/invoke"),
                Map.of("content-type", "application/json"),
                "{\"inputText\":\"hello\"}",
                "AKIDEXAMPLE",
                "wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY",
                "",
                "us-east-1",
                "bedrock",
                Instant.parse("2024-11-02T14:00:00Z"));
        assertTrue(signed.get("Authorization").startsWith("AWS4-HMAC-SHA256 Credential=AKIDEXAMPLE/20241102/us-east-1/bedrock/aws4_request"));
        assertEquals(64, signed.get("Authorization").substring(signed.get("Authorization").lastIndexOf('=') + 1).length());
        Map<String, String> again = AwsSigV4.sign(
                "POST",
                java.net.URI.create("https://bedrock-runtime.us-east-1.amazonaws.com/model/amazon.titan-embed-text-v2:0/invoke"),
                Map.of("content-type", "application/json"),
                "{\"inputText\":\"hello\"}",
                "AKIDEXAMPLE",
                "wJalrXUtnFEMI/K7MDENG+bPxRfiCYEXAMPLEKEY",
                "",
                "us-east-1",
                "bedrock",
                Instant.parse("2024-11-02T14:00:00Z"));
        assertEquals(signed.get("Authorization"), again.get("Authorization"));
    }

    @Test
    void unigramTokenizerEncodesMetaspacePieces() throws Exception {
        Path tokenizer = temp.resolve("tokenizer.json");
        Files.writeString(tokenizer, Files.readString(Path.of("src/test/resources/fixtures/unigram-tokenizer.json")));
        UnigramTokenizer unigram = UnigramTokenizer.load(tokenizer);
        BertWordPieceTokenizer.Encoding encoding = unigram.encode("hello world", 16);
        assertEquals(0, encoding.inputIds()[0]);
        assertEquals(2, encoding.inputIds()[encoding.inputIds().length - 1]);
        assertTrue(encoding.inputIds().length >= 4);
    }

    @Test
    void modelCacheSkipsDownloadWhenFileExists() throws Exception {
        Path cache = temp.resolve("cache");
        Path dir = cache.resolve("multilingual-e5-small");
        Files.createDirectories(dir);
        Files.writeString(dir.resolve("tokenizer.json"), "{}");
        Path found = new ModelCache(cache).ensure("multilingual-e5-small", "tokenizer.json", "https://example.invalid/tokenizer.json");
        assertEquals(dir.resolve("tokenizer.json"), found);
    }

    @Test
    void knowledgeBaseReembedsWhenDimensionChanges() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.includeConfluence = false;
        ConnectorRegistry registry = new ConnectorRegistry(config,
                new JsonHttp(new FixtureTransport(), redactor), Clock.systemUTC());
        try (KnowledgeBase first = new KnowledgeBase(config, registry, new HashEmbeddingProvider(384))) {
            first.ingest();
            assertTrue(first.size() > 0);
        }
        try (KnowledgeBase second = new KnowledgeBase(config, registry, new HashEmbeddingProvider(128))) {
            assertTrue(second.size() > 0);
            assertEquals(128, second.embeddings().dimension());
            try (var store = JdbcVectorStore.sqlite(temp.resolve("kb.sqlite"))) {
                assertEquals(128, store.meta().dimension());
                assertEquals("hash", store.meta().provider());
            }
        }
    }

    private EmbeddingHttp http(FixtureTransport transport) {
        return new EmbeddingHttp(transport, redactor, 2, 0);
    }

    private static AppConfig.Kb kb() {
        AppConfig.Kb kb = new AppConfig.Kb();
        kb.embeddingBatchSize = 16;
        kb.embeddingMaxRetries = 2;
        kb.embeddingRetryBackoffMs = 0;
        return kb;
    }
}
