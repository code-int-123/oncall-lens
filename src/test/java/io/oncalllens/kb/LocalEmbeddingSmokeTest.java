package io.oncalllens.kb;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalEmbeddingSmokeTest {
    @Test
    void localMiniLmProduces384DimVectors() {
        LocalMiniLmEmbeddingProvider provider = new LocalMiniLmEmbeddingProvider();
        float[] vector = provider.embed("checkout-api redis pool timeout");
        assertEquals(384, vector.length);
        double norm = 0;
        for (float v : vector) {
            norm += v * v;
        }
        assertTrue(norm > 0.5);
    }
}
