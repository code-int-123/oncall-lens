package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.TraceEvent;

import java.util.List;
import java.util.Optional;

public interface TraceSource {
    default List<TraceEvent> searchTraces(Queries.TraceQuery query) {
        return List.of();
    }

    default Optional<TraceEvent> getTrace(String traceId) {
        return Optional.empty();
    }
}
