package io.oncalllens.kb;

import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

public final class OpenAiEmbeddingProvider implements EmbeddingProvider {
    private final JsonHttp http;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private volatile int dimension = 1536;

    public OpenAiEmbeddingProvider(JsonHttp http, String baseUrl, String apiKey, String model) {
        this.http = http;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    public String name() {
        return "openai-compatible:" + model;
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public float[] embed(String text) {
        JsonNode root = http.post(baseUrl + "/embeddings",
                Map.of("Authorization", "Bearer " + apiKey),
                Map.of("model", model, "input", List.of(text == null ? "" : text)));
        JsonNode embedding = root.path("data").path(0).path("embedding");
        if (!embedding.isArray() || embedding.size() == 0) {
            throw new IllegalStateException("OpenAI-compatible embeddings response missing data[0].embedding");
        }
        float[] vector = new float[embedding.size()];
        for (int i = 0; i < embedding.size(); i++) {
            vector[i] = (float) embedding.get(i).asDouble();
        }
        dimension = vector.length;
        return vector;
    }
}
