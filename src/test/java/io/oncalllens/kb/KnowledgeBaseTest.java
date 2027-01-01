package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.model.Models.KbHit;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnowledgeBaseTest {
    @TempDir
    Path temp;

    @Test
    void ingestAndSearchDemoRunbooks() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.includeConfluence = false;
        SecretRedactor redactor = new SecretRedactor();
        ConnectorRegistry registry = new ConnectorRegistry(config, new JsonHttp(new JdkHttpTransport(redactor), redactor),
                Clock.systemUTC());
        try (KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider())) {
            int chunks = kb.ingest();
            assertTrue(chunks > 0);
            List<KbHit> hits = kb.search("checkout-api Redis pool maxTotal timeout", 5);
            assertFalse(hits.isEmpty());
            String joined = hits.toString().toLowerCase();
            assertTrue(joined.contains("redis") || joined.contains("pool") || joined.contains("checkout"));
        }
    }

    @Test
    void relativeStorePathFollowsDataDir(@TempDir Path other) {
        AppConfig config = new AppConfig();
        config.dataDir = temp;
        config.kb.store = "data/kb.sqlite";
        assertEquals(temp.resolve("kb.sqlite"), VectorStores.sqlitePath(config));
        config.dataDir = other;
        assertEquals(other.resolve("kb.sqlite"), VectorStores.sqlitePath(config));
    }

    @Test
    void chunkerSplitsMarkdownHeadings() {
        DocumentChunker chunker = new DocumentChunker(80, 10);
        List<String> chunks = chunker.chunk("# Title\n\nIntro paragraph.\n\n## Next\n\nMore details about redis pool exhaustion.");
        assertFalse(chunks.isEmpty());
    }
}
