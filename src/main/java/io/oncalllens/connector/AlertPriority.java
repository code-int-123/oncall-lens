package io.oncalllens.connector;

import io.oncalllens.connector.api.model.Alert;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Ranks alerts so a burst of low-severity noise cannot hide a critical incident,
 * and separates maintenance or silenced alerts from the active set.
 */
public final class AlertPriority {
    private AlertPriority() {}

    public static boolean maintenanceOrSilenced(Alert alert) {
        if (alert == null) {
            return false;
        }
        String blob = ((alert.status() == null ? "" : alert.status()) + " "
                + (alert.title() == null ? "" : alert.title())).toLowerCase(Locale.ROOT);
        return blob.contains("maintenance") || blob.contains("silenced") || blob.contains("suppressed")
                || blob.contains("muted");
    }

    public static List<Alert> active(List<Alert> alerts) {
        List<Alert> out = new ArrayList<>();
        if (alerts == null) {
            return out;
        }
        for (Alert alert : alerts) {
            if (!maintenanceOrSilenced(alert)) {
                out.add(alert);
            }
        }
        out.sort(order());
        return out;
    }

    public static List<Alert> flagged(List<Alert> alerts) {
        List<Alert> out = new ArrayList<>();
        if (alerts == null) {
            return out;
        }
        for (Alert alert : alerts) {
            if (maintenanceOrSilenced(alert)) {
                out.add(alert);
            }
        }
        return out;
    }

    public static Comparator<Alert> order() {
        return Comparator.comparingInt(AlertPriority::severityRank).reversed()
                .thenComparing(Alert::startedAt, Comparator.nullsLast(Comparator.reverseOrder()));
    }

    static int severityRank(Alert alert) {
        String severity = alert == null || alert.severity() == null ? "" : alert.severity().toLowerCase(Locale.ROOT);
        if (severity.contains("crit") || severity.equals("p1") || severity.equals("high")) {
            return 3;
        }
        if (severity.contains("warn") || severity.equals("p2") || severity.equals("medium")) {
            return 2;
        }
        if (severity.isBlank()) {
            return 1;
        }
        return 0;
    }
}
