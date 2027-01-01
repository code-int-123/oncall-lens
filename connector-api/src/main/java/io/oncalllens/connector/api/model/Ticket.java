package io.oncalllens.connector.api.model;

import java.time.Instant;

public record Ticket(
        String id,
        String provider,
        String title,
        String status,
        String service,
        String priority,
        Instant updatedAt,
        String url,
        String snippet
) {}
