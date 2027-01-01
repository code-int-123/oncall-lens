package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class EmbeddingProviders {
    private static final Logger log = LoggerFactory.getLogger(EmbeddingProviders.class);

    private EmbeddingProviders() {}

    public static EmbeddingProvider create(AppConfig config, JsonHttp http) {
        String provider = config.kb.embeddingProvider == null ? "local" : config.kb.embeddingProvider.trim().toLowerCase();
        return switch (provider) {
            case "hash" -> new HashEmbeddingProvider();
            case "openai", "openai-compatible" -> new OpenAiEmbeddingProvider(
                    http, config.kb.openaiBaseUrl, config.kb.openaiApiKey, config.kb.openaiModel);
            default -> localOrHash();
        };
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
}
