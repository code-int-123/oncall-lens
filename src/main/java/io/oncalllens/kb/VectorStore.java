package io.oncalllens.kb;

import io.oncalllens.model.Models.KbHit;

import java.util.List;

public interface VectorStore extends AutoCloseable {
    void clear();

    void upsert(String documentId, String title, String source, String path, String excerpt, float[] embedding);

    default void upsert(String documentId, String title, String source, String path, String excerpt, float[] embedding,
                        String allowedTeams) {
        upsert(documentId, title, source, path, excerpt, embedding);
    }

    int size();

    List<KbHit> search(float[] query, String queryText, int limit);

    default List<KbHit> search(float[] query, String queryText, int limit, java.util.Set<String> teams, boolean admin) {
        return search(query, queryText, limit);
    }

    IndexMeta meta();

    void saveMeta(IndexMeta meta);

    default boolean matches(EmbeddingProvider embeddings) {
        IndexMeta stored = meta();
        if (stored == null || embeddings == null) {
            return stored == null && size() == 0;
        }
        if (!stored.provider().equals(embeddings.name()) || !stored.model().equals(embeddings.model())) {
            return false;
        }
        return embeddings.dimension() <= 0 || stored.dimension() == embeddings.dimension();
    }

    @Override
    void close();

    record IndexMeta(String provider, String model, int dimension) {}
}
