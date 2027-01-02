package io.oncalllens.webhook;

import java.time.Instant;

public record WebhookEvent(
        String source,
        String deliveryId,
        String incidentId,
        String service,
        String title,
        String status,
        Instant occurredAt,
        String raw
) {
    public boolean triggered() {
        String value = status == null ? "" : status.toLowerCase();
        return value.contains("trigger") || value.contains("firing") || value.contains("reopen")
                || value.contains("open") || value.equals("create") || value.equals("new");
    }

    public boolean resolved() {
        String value = status == null ? "" : status.toLowerCase();
        return value.contains("resolv") || value.contains("close") || value.contains("recover")
                || value.contains("ok");
    }
}
