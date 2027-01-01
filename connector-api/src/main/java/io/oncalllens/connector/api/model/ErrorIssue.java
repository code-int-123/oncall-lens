package io.oncalllens.connector.api.model;

import java.time.Instant;

public record ErrorIssue(
        String id,
        String provider,
        String title,
        String service,
        String culprit,
        int count,
        Instant lastSeen,
        String url,
        String sample
) {}
