package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.ChangeEvent;

import java.util.List;

public interface ChangeSource {
    default List<ChangeEvent> recentChanges(Queries.ChangeQuery query) {
        return List.of();
    }
}
