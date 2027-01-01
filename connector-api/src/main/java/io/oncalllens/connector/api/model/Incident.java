package io.oncalllens.connector.api.model;

import java.time.Instant;
import java.util.List;

public record Incident(
        String id,
        String provider,
        String title,
        String service,
        String severity,
        String status,
        Instant startedAt,
        List<String> responders,
        List<String> notes,
        List<TimelineEvent> timeline,
        String url
) {}
