package io.oncalllens.connector;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Map;

public final class ConnectorSupport {
    private ConnectorSupport() {}

    public static Instant parseInstant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException ignored) {
            try {
                return Instant.parse(value.replace(" ", "T") + (value.endsWith("Z") ? "" : "Z"));
            } catch (Exception e) {
                return null;
            }
        }
    }

    public static String severityFromUrgency(String urgency) {
        if (urgency == null) {
            return "unknown";
        }
        return switch (urgency.toLowerCase(Locale.ROOT)) {
            case "high", "critical", "p1", "p2" -> "critical";
            case "medium", "warning", "p3" -> "warning";
            case "low", "info", "p4", "p5" -> "info";
            default -> urgency.toLowerCase(Locale.ROOT);
        };
    }

    public static Map<String, String> pagerDutyHeaders(String token) {
        return Map.of(
                "Authorization", "Token token=" + token,
                "Accept", "application/vnd.pagerduty+json;version=2"
        );
    }

    public static Map<String, String> bearer(String token) {
        return Map.of("Authorization", "Bearer " + token);
    }

    public static String trimSlash(String url) {
        if (url == null) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
