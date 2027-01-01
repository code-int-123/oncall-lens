package io.oncalllens.kb;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

final class EmbeddingVectors {
    private EmbeddingVectors() {}

    static float[] fromArray(JsonNode embedding) {
        if (embedding == null || !embedding.isArray() || embedding.size() == 0) {
            throw new IllegalStateException("Embedding response missing a numeric vector");
        }
        float[] vector = new float[embedding.size()];
        for (int i = 0; i < embedding.size(); i++) {
            vector[i] = (float) embedding.get(i).asDouble();
        }
        return vector;
    }

    static List<float[]> fromOpenAiData(JsonNode root) {
        JsonNode data = root.path("data");
        if (!data.isArray() || data.size() == 0) {
            throw new IllegalStateException("Embeddings response missing data[]");
        }
        List<JsonNode> rows = new ArrayList<>();
        data.forEach(rows::add);
        rows.sort((a, b) -> Integer.compare(a.path("index").asInt(0), b.path("index").asInt(0)));
        List<float[]> vectors = new ArrayList<>();
        for (JsonNode row : rows) {
            vectors.add(fromArray(row.path("embedding")));
        }
        return vectors;
    }

    static List<String> clean(List<String> texts) {
        List<String> out = new ArrayList<>();
        if (texts == null) {
            return out;
        }
        for (String text : texts) {
            out.add(text == null ? "" : text);
        }
        return out;
    }

    static List<List<String>> batches(List<String> texts, int batchSize) {
        List<List<String>> batches = new ArrayList<>();
        int size = Math.max(1, batchSize);
        for (int i = 0; i < texts.size(); i += size) {
            batches.add(texts.subList(i, Math.min(texts.size(), i + size)));
        }
        return batches;
    }
}
