package io.oncalllens.kb;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Local ONNX embedding model loaded from the on-demand cache.
 */
public final class LocalOnnxEmbeddingProvider implements EmbeddingProvider, AutoCloseable {
    private final String modelId;
    private final int dimension;
    private final boolean clsPool;
    private final UnigramTokenizer tokenizer;
    private final OrtEnvironment environment;
    private final OrtSession session;
    private final Set<String> inputNames;

    public LocalOnnxEmbeddingProvider(String modelId, Path modelPath, Path tokenizerPath, int dimension, boolean clsPool) {
        this.modelId = modelId;
        this.dimension = dimension;
        this.clsPool = clsPool;
        this.tokenizer = UnigramTokenizer.load(tokenizerPath);
        try {
            this.environment = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions options = new OrtSession.SessionOptions();
            options.setIntraOpNumThreads(1);
            this.session = environment.createSession(Files.readAllBytes(modelPath), options);
            this.inputNames = session.getInputNames();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load local ONNX model " + modelId, e);
        }
    }

    @Override public String name() { return "local-" + modelId; }
    @Override public String model() { return modelId; }
    @Override public int dimension() { return dimension; }

    @Override
    public synchronized float[] embed(String text) {
        return embedPrefixed(prefix("passage: ", text));
    }

    @Override
    public synchronized float[] embedQuery(String text) {
        return embedPrefixed(prefix("query: ", text));
    }

    private float[] embedPrefixed(String text) {
        BertWordPieceTokenizer.Encoding encoding = tokenizer.encode(text == null ? "" : text, 512);
        try (OnnxTensor inputIds = OnnxTensor.createTensor(environment, new long[][]{encoding.inputIds()});
             OnnxTensor attention = OnnxTensor.createTensor(environment, new long[][]{encoding.attentionMask()})) {
            Map<String, OnnxTensor> inputs = new LinkedHashMap<>();
            inputs.put("input_ids", inputIds);
            inputs.put("attention_mask", attention);
            if (inputNames.contains("token_type_ids")) {
                try (OnnxTensor tokenTypes = OnnxTensor.createTensor(environment, new long[][]{encoding.tokenTypeIds()})) {
                    inputs.put("token_type_ids", tokenTypes);
                    return run(inputs, encoding.attentionMask());
                }
            }
            return run(inputs, encoding.attentionMask());
        } catch (Exception e) {
            throw new IllegalStateException("Local ONNX embedding failed for " + modelId, e);
        }
    }

    private float[] run(Map<String, OnnxTensor> inputs, long[] mask) throws Exception {
        try (OrtSession.Result result = session.run(inputs)) {
            Object value = result.get(0).getValue();
            if (value instanceof float[][] pooled) {
                return l2(pooled[0]);
            }
            float[][][] hidden = (float[][][]) value;
            if (clsPool) {
                return l2(hidden[0][0]);
            }
            return LocalMiniLmEmbeddingProvider.meanPool(hidden[0], mask);
        }
    }

    private String prefix(String prefix, String text) {
        String value = text == null ? "" : text;
        if (!modelId.startsWith("multilingual-e5") || value.startsWith("query: ") || value.startsWith("passage: ")) {
            return value;
        }
        return prefix + value;
    }

    private static float[] l2(float[] vector) {
        double norm = 0;
        for (float v : vector) {
            norm += v * v;
        }
        norm = Math.sqrt(norm);
        if (norm == 0) {
            return vector;
        }
        float[] out = new float[vector.length];
        for (int i = 0; i < vector.length; i++) {
            out[i] = (float) (vector[i] / norm);
        }
        return out;
    }

    public static Spec spec(String requested) {
        String key = requested == null ? "" : requested.trim().toLowerCase(Locale.ROOT);
        return switch (key) {
            case "bge-m3", "local-bge-m3" -> new Spec(
                    "bge-m3",
                    "https://huggingface.co/Xenova/bge-m3/resolve/main/onnx/model_quantized.onnx",
                    "https://huggingface.co/Xenova/bge-m3/resolve/main/tokenizer.json",
                    1024,
                    true);
            case "multilingual-e5", "multilingual-e5-small", "local-multilingual-e5" -> new Spec(
                    "multilingual-e5-small",
                    "https://huggingface.co/Xenova/multilingual-e5-small/resolve/main/onnx/model_quantized.onnx",
                    "https://huggingface.co/Xenova/multilingual-e5-small/resolve/main/tokenizer.json",
                    384,
                    false);
            case "multilingual-e5-base" -> new Spec(
                    "multilingual-e5-base",
                    "https://huggingface.co/Xenova/multilingual-e5-base/resolve/main/onnx/model_quantized.onnx",
                    "https://huggingface.co/Xenova/multilingual-e5-base/resolve/main/tokenizer.json",
                    768,
                    false);
            default -> null;
        };
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (Exception ignored) {
        }
    }

    public record Spec(String id, String modelUrl, String tokenizerUrl, int dimension, boolean clsPool) {}
}
