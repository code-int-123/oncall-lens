package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class OllamaEmbeddingProvider implements EmbeddingProvider {
    private final EmbeddingHttp http;
    private final String url;
    private final String model;
    private final int batchSize;
    private volatile int dimension = 768;

    public OllamaEmbeddingProvider(EmbeddingHttp http, AppConfig.Kb kb) {
        this.http = http;
        String base = AppConfig.notBlank(kb.ollama.url) ? kb.ollama.url : "http://127.0.0.1:11434";
        this.url = OpenAiEmbeddingProvider.trimSlash(base) + "/api/embed";
        this.model = AppConfig.notBlank(kb.ollama.model) ? kb.ollama.model : "nomic-embed-text";
        this.batchSize = Math.max(1, kb.embeddingBatchSize);
    }

    @Override public String name() { return "ollama:" + model; }
    @Override public String model() { return model; }
    @Override public int dimension() { return dimension; }

    @Override
    public float[] embed(String text) {
        return embedBatch(List.of(text == null ? "" : text)).getFirst();
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        List<float[]> vectors = new ArrayList<>();
        for (List<String> batch : EmbeddingVectors.batches(EmbeddingVectors.clean(texts), batchSize)) {
            JsonNode root = http.post(url, Map.of(), Map.of("model", model, "input", batch));
            JsonNode embeddings = root.path("embeddings");
            if (!embeddings.isArray() || embeddings.size() == 0) {
                throw new IllegalStateException("Ollama /api/embed response missing embeddings");
            }
            embeddings.forEach(node -> vectors.add(EmbeddingVectors.fromArray(node)));
        }
        if (!vectors.isEmpty()) {
            dimension = vectors.getFirst().length;
        }
        return vectors;
    }
}
