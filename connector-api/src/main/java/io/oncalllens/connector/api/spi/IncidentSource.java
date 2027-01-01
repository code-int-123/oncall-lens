package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Incident;

import java.util.List;
import java.util.Optional;

public interface IncidentSource {
    default Optional<Incident> getIncident(String id) {
        return Optional.empty();
    }

    default List<Incident> listIncidents(Queries.AlertQuery query) {
        return List.of();
    }
}
