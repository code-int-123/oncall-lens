package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;

import java.util.List;

public interface AlertSource {
    default List<Alert> listAlerts(Queries.AlertQuery query) {
        return List.of();
    }
}
