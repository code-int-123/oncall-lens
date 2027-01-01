package io.opsbridge.kb;

public interface EmbeddingProvider {
    String name();

    int dimension();

    float[] embed(String text);
}
