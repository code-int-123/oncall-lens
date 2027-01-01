package io.oncalllens.kb;

import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;

public final class LocalMiniLmEmbeddingProvider implements EmbeddingProvider {
    private final AllMiniLmL6V2EmbeddingModel model = new AllMiniLmL6V2EmbeddingModel();

    @Override
    public String name() {
        return "local-all-minilm-l6-v2";
    }

    @Override
    public int dimension() {
        return 384;
    }

    @Override
    public float[] embed(String text) {
        return model.embed(text == null ? "" : text).content().vector();
    }
}
