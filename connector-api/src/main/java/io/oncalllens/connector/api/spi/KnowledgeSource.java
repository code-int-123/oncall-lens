package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.model.KbDocument;

import java.util.List;

public interface KnowledgeSource {
    default List<KbDocument> fetchKnowledge() {
        return List.of();
    }
}
