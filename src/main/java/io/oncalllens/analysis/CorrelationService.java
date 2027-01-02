package io.oncalllens.analysis;

import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.change.ChangeSupport;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.MetricSnapshot;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.api.model.TraceEvent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class CorrelationService {
    private final ConnectorRegistry registry;
    private final ChangeRegistry changeRegistry;
    private io.oncalllens.topology.TopologyService topology;

    public CorrelationService(ConnectorRegistry registry) {
        this(registry, null);
    }

    public CorrelationService(ConnectorRegistry registry, ChangeRegistry changeRegistry) {
        this.registry = registry;
        this.changeRegistry = changeRegistry;
    }

    public void setTopology(io.oncalllens.topology.TopologyService topology) {
        this.topology = topology;
    }

    public CorrelationReport correlate(String service, Instant since, Instant until, String incidentId, String channel) {
        Instant windowEnd = until == null ? Instant.now() : until;
        Instant windowStart = since == null ? windowEnd.minusSeconds(60 * 60) : since;
        List<String> errors = new ArrayList<>();

        List<Alert> alerts = new ArrayList<>();
        Queries.AlertQuery alertQuery = new Queries.AlertQuery(null, null, windowStart, windowEnd, 500);
        Queries.AlertQuery scopedIncidents = new Queries.AlertQuery(service, null, windowStart, windowEnd, 500);
        for (OpsConnector connector : registry.with(Capability.ALERTS)) {
            safe(errors, connector.id(), () -> alerts.addAll(connector.listAlerts(alertQuery)));
        }

        List<Incident> incidents = new ArrayList<>();
        if (incidentId != null && !incidentId.isBlank()) {
            for (OpsConnector connector : registry.all()) {
                safe(errors, connector.id(), () -> connector.getIncident(incidentId).ifPresent(incidents::add));
            }
        } else {
            for (OpsConnector connector : registry.with(Capability.INCIDENTS)) {
                safe(errors, connector.id(), () -> incidents.addAll(connector.listIncidents(scopedIncidents)));
            }
        }

        List<ErrorIssue> issues = new ArrayList<>();
        List<LogLine> logs = new ArrayList<>();
        Queries.ErrorQuery errorQuery = new Queries.ErrorQuery(service, windowStart, windowEnd, 50);
        for (OpsConnector connector : registry.with(Capability.ERRORS)) {
            safe(errors, connector.id(), () -> issues.addAll(connector.recentErrors(errorQuery)));
        }
        for (OpsConnector connector : registry.with(Capability.LOGS)) {
            safe(errors, connector.id(), () -> logs.addAll(connector.recentLogs(errorQuery)));
        }
        logs.replaceAll(CorrelationService::clipLog);
        List<Alert> related = new ArrayList<>();
        String signals = signalBlob(service, alerts, logs, issues, incidents);
        for (Alert alert : io.oncalllens.connector.AlertDeduper.dedupe(alerts)) {
            if (relatedAlert(alert, service, incidents, signals) || inBlastRadius(alert, service)
                    || onDependency(alert, service)) {
                related.add(alert);
            }
        }
        alerts.clear();
        alerts.addAll(io.oncalllens.connector.AlertPriority.active(related));

        List<MetricSnapshot> metrics = new ArrayList<>();
        Queries.MetricQuery metricQuery = new Queries.MetricQuery(service, windowStart, windowEnd);
        for (OpsConnector connector : registry.with(Capability.METRICS)) {
            safe(errors, connector.id(), () -> connector.metricsSnapshot(metricQuery).ifPresent(metrics::add));
        }

        List<ChangeEvent> changes = new ArrayList<>();
        Queries.ChangeQuery changeQuery = new Queries.ChangeQuery(service, windowStart.minusSeconds(30 * 60), windowEnd);
        for (OpsConnector connector : registry.with(Capability.CHANGES)) {
            safe(errors, connector.id(), () -> changes.addAll(connector.recentChanges(changeQuery)));
        }
        if (changeRegistry != null) {
            changeRegistry.changes(service, changeQuery.since(), changeQuery.until(), errors)
                    .forEach(record -> changes.add(ChangeSupport.toEvent(record)));
        }

        List<TraceEvent> traces = new ArrayList<>();
        if (changeRegistry != null) {
            changeRegistry.traces(service, null, windowStart, windowEnd, 20, errors)
                    .forEach(summary -> traces.add(ChangeSupport.toEvent(summary)));
        }

        List<Ticket> tickets = new ArrayList<>();
        Queries.TicketQuery ticketQuery = new Queries.TicketQuery(service, service, null, windowStart.minusSeconds(2 * 3600), 50);
        for (OpsConnector connector : registry.with(Capability.TICKETS)) {
            safe(errors, connector.id(), () -> tickets.addAll(connector.searchTickets(ticketQuery)));
        }

        List<ChatMessage> chat = new ArrayList<>();
        if (channel != null && !channel.isBlank()) {
            for (OpsConnector connector : registry.with(Capability.CHAT)) {
                safe(errors, connector.id(), () -> chat.addAll(connector.channelHistory(channel, windowStart.minusSeconds(30 * 60), 50)));
            }
        }

        String summary = buildSummary(service, alerts, issues, logs, changes, tickets, metrics, traces);
        return new CorrelationReport(service, windowStart, windowEnd, alerts, incidents, issues, logs, metrics, changes,
                tickets, chat, traces, errors, summary);
    }

    private static String buildSummary(String service, List<Alert> alerts, List<ErrorIssue> issues, List<LogLine> logs,
                                       List<ChangeEvent> changes, List<Ticket> tickets, List<MetricSnapshot> metrics,
                                       List<TraceEvent> traces) {
        StringBuilder sb = new StringBuilder();
        sb.append("Correlation for ").append(service == null ? "all services" : service).append(": ");
        sb.append(alerts.size()).append(" alerts, ");
        sb.append(issues.size()).append(" error groups, ");
        sb.append(logs.size()).append(" log lines, ");
        sb.append(changes.size()).append(" changes, ");
        sb.append(traces.size()).append(" traces, ");
        sb.append(tickets.size()).append(" tickets. ");
        if (!changes.isEmpty()) {
            sb.append("Recent change: ").append(changes.getFirst().summary()).append(". ");
        }
        if (!traces.isEmpty() && traces.getFirst().error()) {
            sb.append("Error trace: ").append(traces.getFirst().name()).append(". ");
        }
        if (!issues.isEmpty()) {
            sb.append("Top error: ").append(issues.getFirst().title()).append(". ");
        }
        if (!metrics.isEmpty()) {
            sb.append(metrics.getFirst().summary());
        }
        return sb.toString().trim();
    }

    public static boolean relatedAlert(Alert alert, String service, List<Incident> incidents, String signals) {
        if (service == null || service.isBlank()) {
            return true;
        }
        if (contains(alert.service(), service) || contains(alert.title(), service)) {
            return true;
        }
        if (incidents != null) {
            for (Incident incident : incidents) {
                if (sharesTitle(incident.title(), alert.title())) {
                    return true;
                }
            }
        }
        boolean cascade = containsAny(signals, "upstream", "502", "503", "504", "5xx", "dependency", "cascade", "retry storm");
        String alertText = ((alert.title() == null ? "" : alert.title()) + " " + (alert.service() == null ? "" : alert.service()))
                .toLowerCase(java.util.Locale.ROOT);
        return cascade && containsAny(alertText, "upstream", "502", "503", "504", "5xx", "dependent", "dependency");
    }

    private static String signalBlob(String service, List<Alert> alerts, List<LogLine> logs, List<ErrorIssue> issues,
                                     List<Incident> incidents) {
        StringBuilder sb = new StringBuilder();
        if (service != null) {
            sb.append(service).append(' ');
        }
        for (Alert alert : alerts) {
            if (service == null || service.isBlank() || contains(alert.service(), service) || contains(alert.title(), service)) {
                sb.append(alert.title()).append(' ');
            }
        }
        for (LogLine log : logs) {
            sb.append(log.message()).append(' ');
        }
        for (ErrorIssue issue : issues) {
            sb.append(issue.title()).append(' ');
        }
        for (Incident incident : incidents) {
            sb.append(incident.title()).append(' ');
        }
        return sb.toString().toLowerCase(java.util.Locale.ROOT);
    }

    static boolean sharesTitle(String left, String right) {
        java.util.Set<String> shared = tokens(left);
        shared.retainAll(tokens(right));
        return shared.size() >= 2 || shared.stream().anyMatch(token -> token.length() >= 10);
    }

    private static java.util.Set<String> tokens(String text) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (text == null) {
            return out;
        }
        for (String token : text.toLowerCase(java.util.Locale.ROOT).split("[^a-z0-9]+")) {
            if (token.length() >= 4 && !STOP.contains(token)) {
                out.add(token);
            }
        }
        return out;
    }

    private static final java.util.Set<String> STOP = java.util.Set.of(
            "that", "this", "with", "from", "after", "before", "alert", "error", "high", "service",
            "unique", "token", "latency", "errors", "incident");

    private boolean onDependency(Alert alert, String service) {
        if (topology == null || service == null || service.isBlank() || alert == null || alert.service() == null) {
            return false;
        }
        try {
            return topology.downstream(service, null).stream()
                    .anyMatch(item -> item.equalsIgnoreCase(alert.service()));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static LogLine clipLog(LogLine line) {
        if (line == null || line.message() == null || line.message().length() <= 8_000) {
            return line;
        }
        return new LogLine(line.at(), line.service(), line.level(), line.message().substring(0, 8_000), line.provider());
    }

    private boolean inBlastRadius(Alert alert, String service) {
        if (topology == null || service == null || service.isBlank() || alert == null || alert.service() == null) {
            return false;
        }
        try {
            return topology.blastRadius(service, null).stream()
                    .anyMatch(item -> item.equalsIgnoreCase(alert.service()));
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean contains(String value, String needle) {
        return value != null && needle != null && value.toLowerCase(java.util.Locale.ROOT)
                .contains(needle.toLowerCase(java.util.Locale.ROOT));
    }

    private static boolean containsAny(String blob, String... needles) {
        if (blob == null) {
            return false;
        }
        for (String needle : needles) {
            if (blob.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static void safe(List<String> errors, String connector, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            errors.add(connector + ": " + e.getMessage());
        }
    }
}
