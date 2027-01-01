package io.oncalllens.connector.api.model;

import java.time.Instant;
import java.util.Map;

public record Alert(
        String id,
        String provider,
        String title,
        String service,
        String severity,
        String status,
        Instant startedAt,
        String url,
        Map<String, String> labels
) {}
