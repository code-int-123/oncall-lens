package io.oncalllens.connector.api.model;

import java.time.Instant;

public record ChangeEvent(
        String id,
        String provider,
        String service,
        String kind,
        String summary,
        Instant at,
        String actor
) {}
