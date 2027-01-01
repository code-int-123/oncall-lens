package io.oncalllens.kb;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalEmbeddingSmokeTest {
    @Test
    void localMiniLmProduces384DimVectors() {
        try (LocalMiniLmEmbeddingProvider provider = new LocalMiniLmEmbeddingProvider()) {
            float[] relatedA = provider.embed("checkout-api redis pool timeout");
            float[] relatedB = provider.embed("redis connection pool exhausted on checkout");
            float[] unrelated = provider.embed("invoice pdf billing question");
            assertEquals(384, relatedA.length);
            double norm = 0;
            for (float v : relatedA) {
                norm += v * v;
            }
            assertTrue(norm > 0.5);
            assertTrue(cosine(relatedA, relatedB) > cosine(relatedA, unrelated));
        }
    }

    private static double cosine(float[] a, float[] b) {
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }
}
