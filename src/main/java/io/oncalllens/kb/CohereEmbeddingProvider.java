package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class CohereEmbeddingProvider implements EmbeddingProvider {
    private final EmbeddingHttp http;
    private final String apiKey;
    private final String model;
    private final String url;
    private final int batchSize;
    private volatile int dimension = 1024;

    public CohereEmbeddingProvider(EmbeddingHttp http, AppConfig.Kb kb) {
        this.http = http;
        this.apiKey = kb.cohere.apiKey;
        this.model = AppConfig.notBlank(kb.cohere.model) ? kb.cohere.model : "embed-multilingual-v3.0";
        String base = AppConfig.notBlank(kb.cohere.baseUrl) ? kb.cohere.baseUrl.replaceAll("/$", "") : "https://api.cohere.com";
        this.url = base + "/v2/embed";
        this.batchSize = Math.max(1, kb.embeddingBatchSize);
    }

    @Override public String name() { return "cohere:" + model; }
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
            JsonNode root = http.post(url,
                    Map.of("Authorization", "Bearer " + (apiKey == null ? "" : apiKey)),
                    Map.of(
                            "model", model,
                            "texts", batch,
                            "input_type", "search_document",
                            "embedding_types", List.of("float")
                    ));
            JsonNode embeddings = root.path("embeddings").path("float");
            if (!embeddings.isArray() || embeddings.size() == 0) {
                embeddings = root.path("embeddings");
            }
            if (!embeddings.isArray() || embeddings.size() == 0) {
                throw new IllegalStateException("Cohere embed response missing embeddings");
            }
            embeddings.forEach(node -> vectors.add(EmbeddingVectors.fromArray(node)));
        }
        if (!vectors.isEmpty()) {
            dimension = vectors.getFirst().length;
        }
        return vectors;
    }
}
