package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GeminiEmbeddingProvider implements EmbeddingProvider {
    private final EmbeddingHttp http;
    private final AppConfig.Kb kb;
    private final boolean vertex;
    private final String model;
    private final int batchSize;
    private volatile int dimension = 768;

    public GeminiEmbeddingProvider(EmbeddingHttp http, AppConfig.Kb kb, boolean vertex) {
        this.http = http;
        this.kb = kb;
        this.vertex = vertex;
        this.model = vertex
                ? (AppConfig.notBlank(kb.vertex.model) ? kb.vertex.model : "text-embedding-005")
                : (AppConfig.notBlank(kb.gemini.model) ? kb.gemini.model : "text-embedding-004");
        this.batchSize = Math.max(1, kb.embeddingBatchSize);
    }

    @Override public String name() { return (vertex ? "vertex:" : "gemini:") + model; }
    @Override public String model() { return model; }
    @Override public int dimension() { return dimension; }

    @Override
    public float[] embed(String text) {
        return embedBatch(List.of(text == null ? "" : text)).getFirst();
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        List<float[]> vectors = vertex ? embedVertex(texts) : embedGemini(texts);
        if (!vectors.isEmpty()) {
            dimension = vectors.getFirst().length;
        }
        return vectors;
    }

    private List<float[]> embedGemini(List<String> texts) {
        List<float[]> vectors = new ArrayList<>();
        String geminiRoot = AppConfig.notBlank(kb.gemini.baseUrl)
                ? kb.gemini.baseUrl.replaceAll("/$", "")
                : "https://generativelanguage.googleapis.com";
        String url = geminiRoot + "/v1beta/models/" + model
                + ":batchEmbedContents?key=" + (kb.gemini.apiKey == null ? "" : kb.gemini.apiKey);
        for (List<String> batch : EmbeddingVectors.batches(EmbeddingVectors.clean(texts), batchSize)) {
            List<Map<String, Object>> requests = new ArrayList<>();
            for (String text : batch) {
                requests.add(Map.of(
                        "model", "models/" + model,
                        "content", Map.of("parts", List.of(Map.of("text", text)))
                ));
            }
            JsonNode root = http.post(url, Map.of(), Map.of("requests", requests));
            JsonNode embeddings = root.path("embeddings");
            if (!embeddings.isArray() || embeddings.size() == 0) {
                throw new IllegalStateException("Gemini batchEmbedContents response missing embeddings");
            }
            embeddings.forEach(node -> vectors.add(EmbeddingVectors.fromArray(node.path("values"))));
        }
        return vectors;
    }

    private List<float[]> embedVertex(List<String> texts) {
        List<float[]> vectors = new ArrayList<>();
        String location = AppConfig.notBlank(kb.vertex.location) ? kb.vertex.location : "us-central1";
        String vertexRoot = AppConfig.notBlank(kb.vertex.baseUrl)
                ? kb.vertex.baseUrl.replaceAll("/$", "")
                : "https://" + location + "-aiplatform.googleapis.com";
        String url = vertexRoot + "/v1/projects/" + kb.vertex.project
                + "/locations/" + location + "/publishers/google/models/" + model + ":predict";
        Map<String, String> headers = Map.of("Authorization", "Bearer " + (kb.vertex.accessToken == null ? "" : kb.vertex.accessToken));
        for (List<String> batch : EmbeddingVectors.batches(EmbeddingVectors.clean(texts), batchSize)) {
            List<Map<String, Object>> instances = new ArrayList<>();
            for (String text : batch) {
                Map<String, Object> instance = new LinkedHashMap<>();
                instance.put("content", text);
                instance.put("task_type", "RETRIEVAL_DOCUMENT");
                instances.add(instance);
            }
            JsonNode root = http.post(url, headers, Map.of("instances", instances));
            JsonNode predictions = root.path("predictions");
            if (!predictions.isArray() || predictions.size() == 0) {
                throw new IllegalStateException("Vertex predict response missing predictions");
            }
            predictions.forEach(node -> vectors.add(EmbeddingVectors.fromArray(node.path("embeddings").path("values"))));
        }
        return vectors;
    }
}
