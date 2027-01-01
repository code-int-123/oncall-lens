package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class BedrockEmbeddingProvider implements EmbeddingProvider {
    private final EmbeddingHttp http;
    private final AppConfig.Kb kb;
    private final String model;
    private final int batchSize;
    private volatile int dimension;

    public BedrockEmbeddingProvider(EmbeddingHttp http, AppConfig.Kb kb) {
        this.http = http;
        this.kb = kb;
        this.model = AppConfig.notBlank(kb.bedrock.model) ? kb.bedrock.model : "amazon.titan-embed-text-v2:0";
        this.batchSize = Math.max(1, kb.embeddingBatchSize);
        this.dimension = model.toLowerCase(Locale.ROOT).contains("cohere") ? 1024 : 1024;
    }

    @Override public String name() { return "bedrock:" + model; }
    @Override public String model() { return model; }
    @Override public int dimension() { return dimension; }

    @Override
    public float[] embed(String text) {
        return embedBatch(List.of(text == null ? "" : text)).getFirst();
    }

    @Override
    public List<float[]> embedBatch(List<String> texts) {
        List<String> clean = EmbeddingVectors.clean(texts);
        List<float[]> vectors = new ArrayList<>();
        if (cohere()) {
            for (List<String> batch : EmbeddingVectors.batches(clean, batchSize)) {
                vectors.addAll(invokeCohere(batch));
            }
        } else {
            for (String text : clean) {
                vectors.add(invokeTitan(text));
            }
        }
        if (!vectors.isEmpty()) {
            dimension = vectors.getFirst().length;
        }
        return vectors;
    }

    private float[] invokeTitan(String text) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("inputText", text);
        JsonNode root = invoke(body);
        return EmbeddingVectors.fromArray(root.path("embedding"));
    }

    private List<float[]> invokeCohere(List<String> texts) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("texts", texts);
        body.put("input_type", "search_document");
        JsonNode root = invoke(body);
        JsonNode embeddings = root.path("embeddings");
        if (embeddings.isObject()) {
            embeddings = embeddings.path("float");
        }
        if (!embeddings.isArray() || embeddings.size() == 0) {
            throw new IllegalStateException("Bedrock Cohere response missing embeddings");
        }
        List<float[]> vectors = new ArrayList<>();
        embeddings.forEach(node -> vectors.add(EmbeddingVectors.fromArray(node)));
        return vectors;
    }

    private JsonNode invoke(Map<String, Object> body) {
        String region = AppConfig.notBlank(kb.bedrock.region) ? kb.bedrock.region : "us-east-1";
        String url = AppConfig.notBlank(kb.bedrock.endpoint)
                ? kb.bedrock.endpoint.replaceAll("/$", "") + "/model/" + model + "/invoke"
                : "https://bedrock-runtime." + region + ".amazonaws.com/model/" + model + "/invoke";
        String payload = Jsons.stringify(body);
        Map<String, String> headers = AwsSigV4.sign("POST", URI.create(url),
                Map.of("content-type", "application/json", "accept", "application/json"),
                payload, kb.bedrock.accessKey, kb.bedrock.secretKey, kb.bedrock.sessionToken,
                region, "bedrock", Instant.now());
        return http.post(url, headers, body);
    }

    private boolean cohere() {
        return model.toLowerCase(Locale.ROOT).contains("cohere");
    }
}
