package io.oncalllens.connector;

import io.oncalllens.connector.api.model.Alert;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Collapses the same firing alert when more than one incident system reports it.
 * Match is service plus normalised title, within a short start-time window.
 */
public final class AlertDeduper {
    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");

    private AlertDeduper() {}

    public static List<Alert> dedupe(List<Alert> alerts) {
        if (alerts == null || alerts.isEmpty()) {
            return List.of();
        }
        List<Alert> kept = new ArrayList<>();
        // Positions in kept by fingerprint, so a storm of distinct alerts is not compared pair by pair.
        Map<String, List<Integer>> positions = new HashMap<>();
        for (Alert alert : alerts) {
            if (alert == null) {
                continue;
            }
            List<Integer> sameTitle = positions.computeIfAbsent(fingerprint(alert), key -> new ArrayList<>());
            int match = indexOfDuplicate(kept, sameTitle, alert);
            if (match < 0) {
                sameTitle.add(kept.size());
                kept.add(alert);
            } else {
                kept.set(match, merge(kept.get(match), alert));
            }
        }
        return kept;
    }

    private static int indexOfDuplicate(List<Alert> kept, List<Integer> sameTitle, Alert candidate) {
        for (int i : sameTitle) {
            Alert existing = kept.get(i);
            if (closeInTime(existing.startedAt(), candidate.startedAt())
                    && (pagingPair(existing.provider(), candidate.provider())
                    || sameProvider(existing.provider(), candidate.provider()))) {
                return i;
            }
        }
        return -1;
    }

    private static boolean pagingPair(String left, String right) {
        return paging(left) && paging(right);
    }

    private static boolean sameProvider(String left, String right) {
        return left != null && right != null && left.equalsIgnoreCase(right);
    }

    private static boolean paging(String provider) {
        if (provider == null) {
            return false;
        }
        String value = provider.toLowerCase(Locale.ROOT);
        return value.contains("pagerduty") || value.contains("opsgenie");
    }

    static String fingerprint(Alert alert) {
        return normalise(alert.service()) + "|" + normalise(alert.title());
    }

    private static boolean closeInTime(Instant left, Instant right) {
        if (left == null || right == null) {
            return true;
        }
        return Duration.between(left, right).abs().compareTo(WINDOW) <= 0;
    }

    private static Alert merge(Alert first, Alert second) {
        Map<String, String> labels = new LinkedHashMap<>();
        if (first.labels() != null) {
            labels.putAll(first.labels());
        }
        if (second.labels() != null) {
            second.labels().forEach(labels::putIfAbsent);
        }
        labels.put("providers", join(first.provider(), second.provider(), labels.get("providers")));
        labels.put("duplicateIds", join(first.id(), second.id(), labels.get("duplicateIds")));
        Instant started = earliest(first.startedAt(), second.startedAt());
        String provider = labels.get("providers");
        return new Alert(first.id(), provider, first.title(), first.service(), firstNonBlank(first.severity(), second.severity()),
                firstNonBlank(first.status(), second.status()), started, firstNonBlank(first.url(), second.url()), labels);
    }

    private static String join(String left, String right, String existing) {
        LinkedHashMap<String, Boolean> values = new LinkedHashMap<>();
        addParts(values, existing);
        addParts(values, left);
        addParts(values, right);
        return String.join("+", values.keySet());
    }

    private static void addParts(Map<String, Boolean> values, String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        for (String part : raw.split("\\+")) {
            if (!part.isBlank()) {
                values.put(part, Boolean.TRUE);
            }
        }
    }

    private static Instant earliest(Instant left, Instant right) {
        if (left == null) {
            return right;
        }
        if (right == null || left.isBefore(right)) {
            return left;
        }
        return right;
    }

    private static String firstNonBlank(String left, String right) {
        return left != null && !left.isBlank() ? left : right;
    }

    private static String normalise(String value) {
        if (value == null) {
            return "";
        }
        return SEPARATORS.matcher(value.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }
}
