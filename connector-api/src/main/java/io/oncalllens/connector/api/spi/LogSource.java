package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.LogLine;

import java.util.List;

public interface LogSource {
    default List<LogLine> recentLogs(Queries.ErrorQuery query) {
        return List.of();
    }
}
