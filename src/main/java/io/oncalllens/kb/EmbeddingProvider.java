package io.oncalllens.kb;

public interface EmbeddingProvider {
    String name();

    int dimension();

    float[] embed(String text);
}
