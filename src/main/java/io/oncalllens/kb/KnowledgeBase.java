package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.model.KbDocument;
import io.oncalllens.model.Models.KbHit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public final class KnowledgeBase implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(KnowledgeBase.class);

    private final AppConfig config;
    private final ConnectorRegistry registry;
    private final EmbeddingProvider embeddings;
    private final VectorStore store;
    private final DocumentLoader loader = new DocumentLoader();
    private final DocumentChunker chunker = new DocumentChunker();
    private final List<String> lastFetchErrors = new ArrayList<>();

    public KnowledgeBase(AppConfig config, ConnectorRegistry registry, EmbeddingProvider embeddings) {
        this.config = config;
        this.registry = registry;
        this.embeddings = embeddings;
        this.store = VectorStores.open(config);
        if (store.size() > 0 && !store.matches(embeddings)) {
            log.info("Embedding provider/model/dimension changed; re-embedding the knowledge base");
            ingest();
        }
    }

    public EmbeddingProvider embeddings() {
        return embeddings;
    }

    public int size() {
        return store.size();
    }

    public List<String> lastFetchErrors() {
        return List.copyOf(lastFetchErrors);
    }

    public synchronized int ingest() {
        lastFetchErrors.clear();
        List<KbDocument> docs = new ArrayList<>(loader.loadPaths(config.kb.paths));
        List<OpsConnector> knowledge = registry == null ? List.of() : registry.with(Capability.KNOWLEDGE);
        for (OpsConnector connector : knowledge) {
            if ("confluence".equals(connector.id()) && !config.kb.includeConfluence) {
                continue;
            }
            try {
                docs.addAll(connector.fetchKnowledge());
            } catch (RuntimeException e) {
                lastFetchErrors.add(connector.id() + ": " + e.getMessage());
                log.warn("Knowledge fetch from {} failed: {}", connector.id(), e.getMessage());
            }
        }
        store.clear();
        List<PendingChunk> pending = new ArrayList<>();
        for (KbDocument doc : docs) {
            for (String chunk : chunker.chunk(doc.text())) {
                pending.add(new PendingChunk(doc, chunk));
            }
        }
        int batchSize = Math.max(1, config.kb.embeddingBatchSize);
        int chunks = 0;
        int dimension = embeddings.dimension();
        for (int i = 0; i < pending.size(); i += batchSize) {
            List<PendingChunk> batch = pending.subList(i, Math.min(pending.size(), i + batchSize));
            List<String> texts = batch.stream().map(PendingChunk::text).toList();
            List<float[]> vectors = embeddings.embedBatch(texts);
            if (vectors.size() != batch.size()) {
                throw new IllegalStateException("Embedding provider returned " + vectors.size()
                        + " vectors for a batch of " + batch.size());
            }
            for (int j = 0; j < batch.size(); j++) {
                PendingChunk item = batch.get(j);
                float[] vector = vectors.get(j);
                dimension = vector.length;
                store.upsert(item.doc().id(), item.doc().title(), item.doc().source(), item.doc().path(),
                        item.text(), vector, teamsOf(item.doc()));
                chunks++;
            }
        }
        store.saveMeta(new VectorStore.IndexMeta(embeddings.name(), embeddings.model(), dimension));
        log.info("Ingested {} documents into {} chunks using {} ({} dims)",
                docs.size(), chunks, embeddings.name(), dimension);
        return chunks;
    }

    private record PendingChunk(KbDocument doc, String text) {}

    public List<KbHit> search(String query, int limit) {
        if (store.size() == 0 || !store.matches(embeddings)) {
            ingest();
        }
        io.oncalllens.security.Principal principal = io.oncalllens.security.AuthContext.current();
        boolean enforce = config.security.kb.enforce && principal != null && !principal.local();
        return store.search(embeddings.embedQuery(query == null ? "" : query), query, limit <= 0 ? 5 : limit,
                enforce ? principal.teamSet() : null, !enforce || principal.admin());
    }

    private String teamsOf(KbDocument doc) {
        java.util.LinkedHashSet<String> teams = new java.util.LinkedHashSet<>();
        if (doc.allowedTeams() != null) {
            teams.addAll(doc.allowedTeams());
        }
        if (teams.isEmpty() && doc.source() != null && config.kb.spaceTeams.containsKey(doc.source())) {
            teams.addAll(config.kb.spaceTeams.get(doc.source()));
        }
        if (teams.isEmpty() && config.kb.defaultAllowedTeams != null) {
            teams.addAll(config.kb.defaultAllowedTeams);
        }
        return String.join(",", teams);
    }

    @Override
    public void close() {
        store.close();
        if (embeddings instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception ignored) {
            }
        }
    }
}
