package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.Capability;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.model.Models.KbDocument;
import io.oncalllens.model.Models.KbHit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class KnowledgeBase implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(KnowledgeBase.class);

    private final AppConfig config;
    private final ConnectorRegistry registry;
    private final EmbeddingProvider embeddings;
    private final SqliteVectorStore store;
    private final DocumentLoader loader = new DocumentLoader();
    private final DocumentChunker chunker = new DocumentChunker();

    public KnowledgeBase(AppConfig config, ConnectorRegistry registry, EmbeddingProvider embeddings) {
        this.config = config;
        this.registry = registry;
        this.embeddings = embeddings;
        Path storePath = Path.of(config.kb.store);
        if (!storePath.isAbsolute()) {
            storePath = config.dataDir.resolve(storePath.getFileName() == null ? "kb.sqlite" : storePath.getFileName().toString());
            if (config.kb.store.contains("/") || config.kb.store.contains("\\")) {
                storePath = Path.of(config.kb.store);
            }
        }
        this.store = new SqliteVectorStore(storePath);
    }

    public EmbeddingProvider embeddings() {
        return embeddings;
    }

    public int size() {
        return store.size();
    }

    public synchronized int ingest() {
        List<KbDocument> docs = new ArrayList<>(loader.loadPaths(config.kb.paths));
        if (config.kb.includeConfluence) {
            for (OpsConnector connector : registry.with(Capability.KNOWLEDGE)) {
                try {
                    docs.addAll(connector.fetchKnowledge());
                } catch (RuntimeException e) {
                    log.warn("Knowledge fetch from {} failed: {}", connector.id(), e.getMessage());
                }
            }
        }
        store.clear();
        int chunks = 0;
        for (KbDocument doc : docs) {
            for (String chunk : chunker.chunk(doc.text())) {
                store.upsert(doc.id(), doc.title(), doc.source(), doc.path(), chunk, embeddings.embed(chunk));
                chunks++;
            }
        }
        log.info("Ingested {} documents into {} chunks using {}", docs.size(), chunks, embeddings.name());
        return chunks;
    }

    public List<KbHit> search(String query, int limit) {
        if (store.size() == 0) {
            ingest();
        }
        return store.search(embeddings.embed(query == null ? "" : query), query, limit <= 0 ? 5 : limit);
    }

    @Override
    public void close() {
        store.close();
    }
}
