package io.oncalllens.connector.api.model;

import java.time.Instant;
import java.util.List;

public record MetricSnapshot(
        String service,
        String provider,
        Instant windowStart,
        Instant windowEnd,
        List<MetricPoint> points,
        String summary
) {}
