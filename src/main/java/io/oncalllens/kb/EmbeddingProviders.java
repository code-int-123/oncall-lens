package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

public final class EmbeddingProviders {
    private static final Logger log = LoggerFactory.getLogger(EmbeddingProviders.class);

    private EmbeddingProviders() {}

    public static EmbeddingProvider create(AppConfig config, JsonHttp http) {
        String provider = config.kb.embeddingProvider == null ? "local" : config.kb.embeddingProvider.trim().toLowerCase(Locale.ROOT);
        EmbeddingHttp embeddingHttp = new EmbeddingHttp(http.transport(), http.redactor(),
                config.kb.embeddingMaxRetries, config.kb.embeddingRetryBackoffMs);
        return switch (provider) {
            case "hash" -> new HashEmbeddingProvider();
            case "openai", "openai-compatible" -> new OpenAiEmbeddingProvider(
                    embeddingHttp,
                    OpenAiEmbeddingProvider.trimSlash(config.kb.openaiBaseUrl) + "/embeddings",
                    Map.of("Authorization", "Bearer " + nullToEmpty(config.kb.openaiApiKey)),
                    config.kb.openaiModel, "openai-compatible", config.kb.embeddingBatchSize, Map.of(), 1536);
            case "azure-openai", "azure" -> new AzureOpenAiEmbeddingProvider(embeddingHttp, config.kb);
            case "ollama" -> new OllamaEmbeddingProvider(embeddingHttp, config.kb);
            case "bedrock" -> new BedrockEmbeddingProvider(embeddingHttp, config.kb);
            case "gemini" -> new GeminiEmbeddingProvider(embeddingHttp, config.kb, false);
            case "vertex", "vertex-ai" -> new GeminiEmbeddingProvider(embeddingHttp, config.kb, true);
            case "cohere" -> new CohereEmbeddingProvider(embeddingHttp, config.kb);
            case "voyage", "voyageai" -> compatible(embeddingHttp, embeddingsUrl(config.kb.voyage.baseUrl, "https://api.voyageai.com/v1"),
                    config.kb.voyage.apiKey, first(config.kb.voyage.model, "voyage-3"), "voyage", config.kb.embeddingBatchSize, 1024);
            case "mistral" -> compatible(embeddingHttp, embeddingsUrl(config.kb.mistral.baseUrl, "https://api.mistral.ai/v1"),
                    config.kb.mistral.apiKey, first(config.kb.mistral.model, "mistral-embed"), "mistral", config.kb.embeddingBatchSize, 1024);
            case "jina" -> compatible(embeddingHttp, embeddingsUrl(config.kb.jina.baseUrl, "https://api.jina.ai/v1"),
                    config.kb.jina.apiKey, first(config.kb.jina.model, "jina-embeddings-v3"), "jina", config.kb.embeddingBatchSize, 1024);
            case "bge-m3", "multilingual-e5", "multilingual-e5-small", "multilingual-e5-base", "local-bge-m3", "local-multilingual-e5" ->
                    localOnnx(config, provider);
            default -> localOrHash();
        };
    }

    private static EmbeddingProvider compatible(EmbeddingHttp http, String url, String apiKey, String model,
                                                String name, int batchSize, int dimension) {
        return new OpenAiEmbeddingProvider(http, url,
                Map.of("Authorization", "Bearer " + nullToEmpty(apiKey)),
                model, name, batchSize, Map.of(), dimension);
    }

    private static EmbeddingProvider localOnnx(AppConfig config, String provider) {
        LocalOnnxEmbeddingProvider.Spec spec = LocalOnnxEmbeddingProvider.spec(provider);
        if (spec == null) {
            return localOrHash();
        }
        try {
            Path cache = cacheDir(config);
            ModelCache models = new ModelCache(cache);
            String modelUrl = AppConfig.notBlank(config.kb.localModelUrl) ? config.kb.localModelUrl : spec.modelUrl();
            String tokenizerUrl = AppConfig.notBlank(config.kb.localTokenizerUrl) ? config.kb.localTokenizerUrl : spec.tokenizerUrl();
            Path model = models.ensure(spec.id(), "model_quantized.onnx", modelUrl);
            Path tokenizer = models.ensure(spec.id(), "tokenizer.json", tokenizerUrl);
            LocalOnnxEmbeddingProvider local = new LocalOnnxEmbeddingProvider(
                    spec.id(), model, tokenizer, spec.dimension(), spec.clsPool());
            local.embed("oncall-lens warmup");
            return local;
        } catch (Throwable t) {
            log.warn("Local model {} failed to load ({}). Falling back to hash embeddings.", provider, t.toString());
            return new HashEmbeddingProvider();
        }
    }

    private static EmbeddingProvider localOrHash() {
        try {
            LocalMiniLmEmbeddingProvider local = new LocalMiniLmEmbeddingProvider();
            local.embed("oncall-lens warmup");
            return local;
        } catch (Throwable t) {
            log.warn("Local MiniLM model failed to load ({}). Falling back to hash embeddings.", t.toString());
            return new HashEmbeddingProvider();
        }
    }

    static Path cacheDir(AppConfig config) {
        if (AppConfig.notBlank(config.kb.embeddingCacheDir)) {
            return Path.of(config.kb.embeddingCacheDir);
        }
        return config.dataDir.resolve("embeddings");
    }

    private static String embeddingsUrl(String configured, String fallback) {
        String base = AppConfig.notBlank(configured) ? configured : fallback;
        String trimmed = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        return trimmed.endsWith("/embeddings") ? trimmed : trimmed + "/embeddings";
    }

    private static String first(String value, String fallback) {
        return AppConfig.notBlank(value) ? value : fallback;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
