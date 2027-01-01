package io.oncalllens.kb;

import io.oncalllens.http.JsonHttp;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class OpenAiEmbeddingProvider implements EmbeddingProvider {
    private final EmbeddingHttp http;
    private final String url;
    private final Map<String, String> headers;
    private final String model;
    private final String providerName;
    private final int batchSize;
    private final Map<String, Object> extraBody;
    private volatile int dimension;

    public OpenAiEmbeddingProvider(JsonHttp http, String baseUrl, String apiKey, String model) {
        this(new EmbeddingHttp(http.transport(), http.redactor(), 4, 200),
                trimSlash(baseUrl) + "/embeddings",
                Map.of("Authorization", "Bearer " + (apiKey == null ? "" : apiKey)),
                model, "openai-compatible", 16, Map.of(), 1536);
    }

    public OpenAiEmbeddingProvider(EmbeddingHttp http, String url, Map<String, String> headers, String model,
                                   String providerName, int batchSize, Map<String, Object> extraBody, int dimension) {
        this.http = http;
        this.url = url;
        this.headers = headers == null ? Map.of() : headers;
        this.model = model;
        this.providerName = providerName;
        this.batchSize = Math.max(1, batchSize);
        this.extraBody = extraBody == null ? Map.of() : extraBody;
        this.dimension = dimension;
    }

    @Override
    public String name() {
        return providerName + ":" + model;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public float[] embed(String text) {
        return embedBatch(List.of(text == null ? "" : text)).getFirst();
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        List<String> clean = EmbeddingVectors.clean(texts);
        List<float[]> vectors = new ArrayList<>();
        for (List<String> batch : EmbeddingVectors.batches(clean, batchSize)) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("input", batch);
            body.putAll(extraBody);
            JsonNode root = http.post(url, headers, body);
            vectors.addAll(EmbeddingVectors.fromOpenAiData(root));
        }
        if (!vectors.isEmpty()) {
            dimension = vectors.getFirst().length;
        }
        return vectors;
    }

    static String trimSlash(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
