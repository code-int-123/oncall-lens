package io.oncalllens.connector.api;

import java.time.Instant;

public record Health(boolean ok, String status, String message, Instant checkedAt) {
    public static Health ok(String message) {
        return new Health(true, "ok", message == null ? "" : message, Instant.now());
    }

    public static Health down(String message) {
        return new Health(false, "down", message == null ? "" : message, Instant.now());
    }

    public static Health degraded(String message) {
        return new Health(false, "degraded", message == null ? "" : message, Instant.now());
    }
}
