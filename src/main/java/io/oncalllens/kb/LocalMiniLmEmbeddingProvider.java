package io.oncalllens.kb;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * In-process quantized all-MiniLM-L6-v2 embeddings via ONNX Runtime.
 * LangChain4j and DJL are not required at runtime.
 */
public final class LocalMiniLmEmbeddingProvider implements EmbeddingProvider, AutoCloseable {
    static final int MAX_LENGTH = 256;

    private final BertWordPieceTokenizer tokenizer;
    private final OrtEnvironment environment;
    private final OrtSession session;

    public LocalMiniLmEmbeddingProvider() {
        this.tokenizer = BertWordPieceTokenizer.loadDefault();
        try (InputStream in = LocalMiniLmEmbeddingProvider.class.getResourceAsStream("/all-minilm-l6-v2-q.onnx")) {
            if (in == null) {
                throw new IllegalStateException("Missing quantized MiniLM ONNX model on the classpath");
            }
            this.environment = OrtEnvironment.getEnvironment();
            OrtSession.SessionOptions options = new OrtSession.SessionOptions();
            options.setIntraOpNumThreads(1);
            this.session = environment.createSession(in.readAllBytes(), options);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load local MiniLM model", e);
        }
    }

    @Override
    public String name() {
        return "local-all-minilm-l6-v2-q";
    }

    @Override
    public int dimension() {
        return 384;
    }

    @Override
    public synchronized float[] embed(String text) {
        BertWordPieceTokenizer.Encoding encoding = tokenizer.encode(text == null ? "" : text, MAX_LENGTH);
        try (OnnxTensor inputIds = OnnxTensor.createTensor(environment, new long[][]{encoding.inputIds()});
             OnnxTensor attention = OnnxTensor.createTensor(environment, new long[][]{encoding.attentionMask()});
             OnnxTensor tokenTypes = OnnxTensor.createTensor(environment, new long[][]{encoding.tokenTypeIds()})) {
            Map<String, OnnxTensor> inputs = new LinkedHashMap<>();
            inputs.put("input_ids", inputIds);
            inputs.put("attention_mask", attention);
            inputs.put("token_type_ids", tokenTypes);
            try (OrtSession.Result result = session.run(inputs)) {
                float[][][] hidden = (float[][][]) result.get(0).getValue();
                return meanPool(hidden[0], encoding.attentionMask());
            }
        } catch (Exception e) {
            throw new IllegalStateException("Local MiniLM embedding failed", e);
        }
    }

    static float[] meanPool(float[][] tokenEmbeddings, long[] attentionMask) {
        int dim = tokenEmbeddings[0].length;
        float[] pooled = new float[dim];
        int count = 0;
        for (int i = 0; i < tokenEmbeddings.length; i++) {
            if (attentionMask[i] == 0L) {
                continue;
            }
            count++;
            for (int d = 0; d < dim; d++) {
                pooled[d] += tokenEmbeddings[i][d];
            }
        }
        if (count == 0) {
            return pooled;
        }
        double norm = 0;
        for (int d = 0; d < dim; d++) {
            pooled[d] /= count;
            norm += pooled[d] * pooled[d];
        }
        norm = Math.sqrt(norm);
        if (norm > 0) {
            for (int d = 0; d < dim; d++) {
                pooled[d] /= (float) norm;
            }
        }
        return pooled;
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (Exception ignored) {
        }
    }
}
