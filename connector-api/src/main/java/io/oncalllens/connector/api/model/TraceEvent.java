package io.oncalllens.connector.api.model;

import java.time.Instant;

public record TraceEvent(
        String traceId,
        String provider,
        String service,
        String name,
        Instant startedAt,
        long durationMs,
        boolean error,
        String ref
) {}
