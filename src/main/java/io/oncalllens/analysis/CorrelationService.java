package io.oncalllens.analysis;

import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.change.ChangeSupport;
import io.oncalllens.connector.Capability;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.Queries;
import io.oncalllens.model.Models.Alert;
import io.oncalllens.model.Models.ChangeEvent;
import io.oncalllens.model.Models.ChatMessage;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.model.Models.ErrorIssue;
import io.oncalllens.model.Models.Incident;
import io.oncalllens.model.Models.LogLine;
import io.oncalllens.model.Models.MetricSnapshot;
import io.oncalllens.model.Models.Ticket;
import io.oncalllens.model.Models.TraceEvent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class CorrelationService {
    private final ConnectorRegistry registry;
    private final ChangeRegistry changeRegistry;

    public CorrelationService(ConnectorRegistry registry) {
        this(registry, null);
    }

    public CorrelationService(ConnectorRegistry registry, ChangeRegistry changeRegistry) {
        this.registry = registry;
        this.changeRegistry = changeRegistry;
    }

    public CorrelationReport correlate(String service, Instant since, Instant until, String incidentId, String channel) {
        Instant windowEnd = until == null ? Instant.now() : until;
        Instant windowStart = since == null ? windowEnd.minusSeconds(60 * 60) : since;
        List<String> errors = new ArrayList<>();

        List<Alert> alerts = new ArrayList<>();
        Queries.AlertQuery alertQuery = new Queries.AlertQuery(service, null, windowStart, windowEnd, 50);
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
                safe(errors, connector.id(), () -> incidents.addAll(connector.listIncidents(alertQuery)));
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
        String chatChannel = channel;
        if ((chatChannel == null || chatChannel.isBlank()) && incidentId != null) {
            chatChannel = incidentId.toLowerCase().replace("inc-", "inc-");
        }
        if (chatChannel != null && !chatChannel.isBlank()) {
            String resolved = chatChannel;
            for (OpsConnector connector : registry.with(Capability.CHAT)) {
                safe(errors, connector.id(), () -> chat.addAll(connector.channelHistory(resolved, windowStart.minusSeconds(30 * 60), 50)));
            }
        } else {
            for (OpsConnector connector : registry.with(Capability.CHAT)) {
                safe(errors, connector.id(), () -> chat.addAll(connector.channelHistory("inc-4821", windowStart.minusSeconds(30 * 60), 50)));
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

    private static void safe(List<String> errors, String connector, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            errors.add(connector + ": " + e.getMessage());
        }
    }
}
