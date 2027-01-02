package io.oncalllens.connector;

import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.Ticket;

import java.time.Instant;
import java.util.Locale;

public final class Filters {
    private Filters() {}

    public static boolean alertMatches(Alert alert, Queries.AlertQuery query) {
        if (query == null) {
            return true;
        }
        if (notBlank(query.service()) && !contains(alert.service(), query.service()) && !contains(alert.title(), query.service())) {
            return false;
        }
        if (notBlank(query.severity()) && !equalsIgnore(alert.severity(), query.severity())) {
            return false;
        }
        if (query.since() != null && alert.startedAt() != null
                && alert.startedAt().isBefore(query.since().minusSeconds(300))) {
            return false;
        }
        if (query.until() != null && alert.startedAt() != null
                && alert.startedAt().isAfter(query.until().plusSeconds(300))) {
            return false;
        }
        return true;
    }

    public static boolean ticketMatches(Ticket ticket, Queries.TicketQuery query) {
        if (query == null) {
            return true;
        }
        if (notBlank(query.service()) && !contains(ticket.service(), query.service()) && !contains(ticket.title(), query.service())
                && !contains(ticket.snippet(), query.service())) {
            return false;
        }
        if (notBlank(query.status()) && !equalsIgnore(ticket.status(), query.status())) {
            return false;
        }
        if (notBlank(query.query())) {
            String q = query.query().toLowerCase(Locale.ROOT);
            String hay = (ticket.title() + " " + ticket.snippet() + " " + ticket.id() + " " + ticket.service()).toLowerCase(Locale.ROOT);
            if (!hay.contains(q)) {
                return false;
            }
        }
        if (query.since() != null && ticket.updatedAt() != null && ticket.updatedAt().isBefore(query.since())) {
            return false;
        }
        return true;
    }

    public static boolean inWindow(Instant at, Instant since, Instant until) {
        if (at == null) {
            return true;
        }
        if (since != null && at.isBefore(since)) {
            return false;
        }
        if (until != null && at.isAfter(until)) {
            return false;
        }
        return true;
    }

    public static boolean serviceMatches(String value, String service) {
        return !notBlank(service) || contains(value, service);
    }

    private static boolean contains(String value, String needle) {
        return value != null && needle != null && value.toLowerCase(Locale.ROOT).contains(needle.toLowerCase(Locale.ROOT));
    }

    private static boolean equalsIgnore(String a, String b) {
        return a != null && b != null && a.equalsIgnoreCase(b);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
