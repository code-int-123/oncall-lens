package io.oncalllens.kb;

import io.oncalllens.model.Models.KbHit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated
class PostgresVectorStoreTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "ONCALL_LENS_TEST_POSTGRES_URL", matches = ".+")
    void ingestAndSearchAgainstPostgres() {
        String url = System.getenv("ONCALL_LENS_TEST_POSTGRES_URL");
        String user = envOr("ONCALL_LENS_TEST_POSTGRES_USER", "oncalllens");
        String password = envOr("ONCALL_LENS_TEST_POSTGRES_PASSWORD", "oncalllens");
        try (JdbcVectorStore store = JdbcVectorStore.postgres(url, user, password)) {
            store.clear();
            HashEmbeddingProvider embeddings = new HashEmbeddingProvider();
            store.upsert("doc-1", "Redis pool", "runbook", "demo/kb/runbooks/redis-connection-pool.md",
                    "checkout-api Redis pool maxTotal timeout", embeddings.embed("checkout-api Redis pool maxTotal timeout"));
            assertTrue(store.size() > 0);
            List<KbHit> hits = store.search(embeddings.embed("Redis pool timeout"), "Redis pool timeout", 5);
            assertFalse(hits.isEmpty());
            assertTrue(hits.getFirst().excerpt().toLowerCase().contains("redis"));
        }
    }

    private static String envOr(String key, String fallback) {
        String value = System.getenv(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
