package io.oncalllens.kb;

import java.util.ArrayList;
import java.util.List;

public interface EmbeddingProvider {
    String name();

    default String model() {
        return name();
    }

    int dimension();

    float[] embed(String text);

    default float[] embedQuery(String text) {
        return embed(text);
    }

    default List<float[]> embedBatch(List<String> texts) {
        List<float[]> vectors = new ArrayList<>();
        if (texts == null) {
            return vectors;
        }
        for (String text : texts) {
            vectors.add(embed(text));
        }
        return vectors;
    }
}
