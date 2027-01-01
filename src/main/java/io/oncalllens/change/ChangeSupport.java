package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.change.ChangeModels.TraceSummary;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.TraceEvent;

import java.time.Instant;
import java.util.Locale;

public final class ChangeSupport {
    private ChangeSupport() {}

    public static boolean matches(String service, String... values) {
        if (service == null || service.isBlank()) {
            return true;
        }
        String needle = service.toLowerCase(Locale.ROOT);
        for (String value : values) {
            if (value != null && value.toLowerCase(Locale.ROOT).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    public static boolean inWindow(Instant at, Instant since, Instant until) {
        if (at == null) {
            return true;
        }
        if (since != null && at.isBefore(since)) {
            return false;
        }
        return until == null || !at.isAfter(until);
    }

    public static Instant parseTime(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            double raw = n.doubleValue();
            if (raw > 100_000_000_000_000_000L) {
                return Instant.ofEpochMilli((long) (raw / 1_000_000L));
            }
            if (raw > 100_000_000_000_000L) {
                return Instant.ofEpochMilli((long) (raw / 1_000L));
            }
            if (raw > 100_000_000_000L) {
                return Instant.ofEpochMilli((long) raw);
            }
            return Instant.ofEpochSecond((long) raw);
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.chars().allMatch(ch -> Character.isDigit(ch) || ch == '.')) {
            try {
                return parseTime(Double.parseDouble(text));
            } catch (NumberFormatException ignored) {
                return ConnectorSupport.parseInstant(text);
            }
        }
        Instant parsed = ConnectorSupport.parseInstant(text);
        if (parsed != null) {
            return parsed;
        }
        try {
            return Instant.parse(text.endsWith("Z") || text.contains("+") ? text : text + "Z");
        } catch (Exception e) {
            return null;
        }
    }

    public static ChangeEvent toEvent(ChangeRecord record) {
        return new ChangeEvent(record.id(), record.source(), record.service(), record.kind(),
                record.summary(), record.at(), record.actor());
    }

    public static TraceEvent toEvent(TraceSummary summary) {
        return new TraceEvent(summary.traceId(), summary.source(), summary.service(), summary.name(),
                summary.startedAt(), summary.durationMs(), summary.error(), summary.ref());
    }

    public static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
