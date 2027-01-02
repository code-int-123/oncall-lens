package io.oncalllens.connector;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Map;

public final class ConnectorSupport {
    private ConnectorSupport() {}

    public static Instant parseInstant(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.matches(".*[+-]\\d{4}")) {
            trimmed = trimmed.replaceFirst("([+-]\\d{2})(\\d{2})$", "$1:$2");
        }
        try {
            return Instant.parse(trimmed);
        } catch (DateTimeParseException ignored) {
            // try offset, zone, local, and epoch forms below
        }
        try {
            return OffsetDateTime.parse(trimmed).toInstant();
        } catch (DateTimeParseException ignored) {
            // continue
        }
        try {
            return ZonedDateTime.parse(trimmed).toInstant();
        } catch (DateTimeParseException ignored) {
            // continue
        }
        Instant zoned = parseZonedLocal(trimmed);
        if (zoned != null) {
            return zoned;
        }
        try {
            String local = trimmed.replace(" ", "T");
            if (local.endsWith("Z") || local.contains("+") || local.lastIndexOf('-') > 10) {
                return Instant.parse(local.endsWith("Z") ? local : local);
            }
            return LocalDateTime.parse(local, DateTimeFormatter.ISO_LOCAL_DATE_TIME).toInstant(ZoneOffset.UTC);
        } catch (RuntimeException ignored) {
            // continue
        }
        try {
            long epoch = Long.parseLong(trimmed);
            return epoch > 10_000_000_000L ? Instant.ofEpochMilli(epoch) : Instant.ofEpochSecond(epoch);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Instant parseZonedLocal(String value) {
        String text = value.replace(" ", "T");
        int zoneAt = text.lastIndexOf('[');
        String zone = null;
        String local = text;
        if (zoneAt > 10 && text.endsWith("]")) {
            zone = text.substring(zoneAt + 1, text.length() - 1);
            local = text.substring(0, zoneAt);
        } else {
            int space = value.lastIndexOf(' ');
            if (space > 10) {
                zone = value.substring(space + 1).trim();
                local = value.substring(0, space).trim().replace(" ", "T");
            }
        }
        if (zone == null || zone.isBlank() || local.length() < 16) {
            return null;
        }
        try {
            java.time.ZoneId id = java.time.ZoneId.of(zone);
            String bare = local;
            if (bare.endsWith("Z")) {
                bare = bare.substring(0, bare.length() - 1);
            }
            LocalDateTime dateTime = LocalDateTime.parse(bare, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            return dateTime.atZone(id).toInstant();
        } catch (RuntimeException ignored) {
            return null;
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

    public static String nextLink(tools.jackson.databind.JsonNode root) {
        if (root == null) {
            return "";
        }
        String next = root.path("paging").path("next").asString("");
        if (next.isBlank()) {
            next = root.path("next_page").asString("");
        }
        if (next.isBlank()) {
            next = root.path("_links").path("next").asString("");
        }
        if (next.isBlank()) {
            next = root.path("links").path("next").asString("");
        }
        return next;
    }

    public static String nextFromLinkHeader(String link) {
        if (link == null || link.isBlank()) {
            return "";
        }
        for (String part : link.split(",")) {
            String item = part.trim();
            if (item.contains("rel=\"next\"") || item.contains("rel=next")) {
                int start = item.indexOf('<');
                int end = item.indexOf('>');
                if (start >= 0 && end > start) {
                    return item.substring(start + 1, end);
                }
            }
        }
        return "";
    }

    public static String absoluteUrl(String base, String next) {
        if (next == null || next.isBlank()) {
            return "";
        }
        if (next.startsWith("http://") || next.startsWith("https://")) {
            return next;
        }
        String root = trimSlash(base);
        return next.startsWith("/") ? root + next : root + "/" + next;
    }
}
