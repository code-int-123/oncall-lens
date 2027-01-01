package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.MetricSnapshot;

import java.util.Optional;

/** Snapshot metrics for correlation. Distinct from the host PromQL metrics backends. */
public interface MetricsSource {
    default Optional<MetricSnapshot> metricsSnapshot(Queries.MetricQuery query) {
        return Optional.empty();
    }
}
