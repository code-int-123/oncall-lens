package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.ErrorIssue;

import java.util.List;

public interface ErrorSource {
    default List<ErrorIssue> recentErrors(Queries.ErrorQuery query) {
        return List.of();
    }
}
