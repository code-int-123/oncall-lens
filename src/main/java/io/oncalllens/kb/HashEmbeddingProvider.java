package io.oncalllens.kb;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Deterministic bag-of-tokens embedding used in tests and as a fallback when
 * the local ONNX model cannot be loaded.
 */
public final class HashEmbeddingProvider implements EmbeddingProvider {
    private final int dimension;

    public HashEmbeddingProvider() {
        this(384);
    }

    public HashEmbeddingProvider(int dimension) {
        this.dimension = dimension;
    }

    @Override
    public String name() {
        return "hash";
    }

    @Override
    public String model() {
        return "hash-" + dimension;
    }

    @Override
    public int dimension() {
        return dimension;
    }

    @Override
    public float[] embed(String text) {
        float[] vector = new float[dimension];
        if (text == null || text.isBlank()) {
            return vector;
        }
        String[] tokens = text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        for (String token : tokens) {
            if (token.length() < 2) {
                continue;
            }
            int hash = murmur(token);
            int idx = Math.floorMod(hash, dimension);
            vector[idx] += 1.0f;
            int idx2 = Math.floorMod(hash * 31 + 17, dimension);
            vector[idx2] += 0.5f;
        }
        normalize(vector);
        return vector;
    }

    static void normalize(float[] vector) {
        double sum = 0;
        for (float v : vector) {
            sum += v * v;
        }
        if (sum == 0) {
            return;
        }
        float norm = (float) Math.sqrt(sum);
        for (int i = 0; i < vector.length; i++) {
            vector[i] /= norm;
        }
    }

    private static int murmur(String token) {
        byte[] data = token.getBytes(StandardCharsets.UTF_8);
        int h = 0x9747b28c;
        for (byte b : data) {
            h ^= b;
            h *= 0x5bd1e995;
            h ^= h >>> 15;
        }
        return h;
    }
}
