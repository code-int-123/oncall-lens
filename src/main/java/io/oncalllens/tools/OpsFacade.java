package io.oncalllens.tools;

import io.oncalllens.analysis.CorrelationService;
import io.oncalllens.analysis.RootCauseAnalyzer;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.Capability;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.Queries;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.model.Models.Alert;
import io.oncalllens.model.Models.ChangeEvent;
import io.oncalllens.model.Models.ChatMessage;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.model.Models.ErrorIssue;
import io.oncalllens.model.Models.Incident;
import io.oncalllens.model.Models.KbHit;
import io.oncalllens.model.Models.LogLine;
import io.oncalllens.model.Models.MetricSnapshot;
import io.oncalllens.model.Models.RootCauseReport;
import io.oncalllens.model.Models.Ticket;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class OpsFacade {
    private final AppConfig config;
    private final ConnectorRegistry registry;
    private final KnowledgeBase knowledgeBase;
    private final CorrelationService correlation;
    private final RootCauseAnalyzer analyzer;

    public OpsFacade(AppConfig config, ConnectorRegistry registry, KnowledgeBase knowledgeBase) {
        this.config = config;
        this.registry = registry;
        this.knowledgeBase = knowledgeBase;
        this.correlation = new CorrelationService(registry);
        this.analyzer = new RootCauseAnalyzer(knowledgeBase);
    }

    public Map<String, Object> listConnectors() {
        return Map.of("demo", config.demo, "writesEnabled", config.writesEnabled, "connectors", registry.statuses(config));
    }

    public Map<String, Object> listActiveAlerts(String service, String severity, Integer sinceMinutes, Integer limit) {
        Instant since = sinceMinutes == null ? Instant.now().minusSeconds(6 * 3600) : Instant.now().minusSeconds(sinceMinutes * 60L);
        Queries.AlertQuery query = new Queries.AlertQuery(service, severity, since, Instant.now(), limit == null ? 50 : limit);
        List<Alert> alerts = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.ALERTS)) {
            try {
                alerts.addAll(connector.listAlerts(query));
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        return result("alerts", alerts, errors);
    }

    public Map<String, Object> getIncident(String id, String provider) {
        List<Incident> found = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        List<OpsConnector> connectors = provider == null || provider.isBlank()
                ? registry.all()
                : registry.find(provider).stream().toList();
        for (OpsConnector connector : connectors) {
            try {
                connector.getIncident(id).ifPresent(found::add);
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        if (found.isEmpty()) {
            return Map.of("found", false, "id", id, "errors", errors);
        }
        return Map.of("found", true, "incidents", found, "errors", errors);
    }

    public Map<String, Object> searchTickets(String query, String service, String status, Integer sinceMinutes) {
        Instant since = sinceMinutes == null ? null : Instant.now().minusSeconds(sinceMinutes * 60L);
        Queries.TicketQuery tq = new Queries.TicketQuery(query, service, status, since, 50);
        List<Ticket> tickets = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.TICKETS)) {
            try {
                tickets.addAll(connector.searchTickets(tq));
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        return result("tickets", tickets, errors);
    }

    public Map<String, Object> getRecentErrors(String service, Integer windowMinutes) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 60 : windowMinutes) * 60L);
        Queries.ErrorQuery query = new Queries.ErrorQuery(service, since, until, 50);
        List<ErrorIssue> errors = new ArrayList<>();
        List<LogLine> logs = new ArrayList<>();
        List<String> connectorErrors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.ERRORS)) {
            try {
                errors.addAll(connector.recentErrors(query));
            } catch (RuntimeException e) {
                connectorErrors.add(connector.id() + ": " + e.getMessage());
            }
        }
        for (OpsConnector connector : registry.with(Capability.LOGS)) {
            try {
                logs.addAll(connector.recentLogs(query));
            } catch (RuntimeException e) {
                connectorErrors.add(connector.id() + ": " + e.getMessage());
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("service", service);
        out.put("windowStart", since.toString());
        out.put("windowEnd", until.toString());
        out.put("errors", errors);
        out.put("logs", logs);
        out.put("connectorErrors", connectorErrors);
        return out;
    }

    public Map<String, Object> getMetricsSnapshot(String service, Integer windowMinutes) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 60 : windowMinutes) * 60L);
        Queries.MetricQuery query = new Queries.MetricQuery(service, since, until);
        List<MetricSnapshot> snapshots = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.METRICS)) {
            try {
                connector.metricsSnapshot(query).ifPresent(snapshots::add);
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        return result("snapshots", snapshots, errors);
    }

    public Map<String, Object> getChannelHistory(String channel, Integer sinceMinutes) {
        Instant since = Instant.now().minusSeconds((sinceMinutes == null ? 120 : sinceMinutes) * 60L);
        List<ChatMessage> messages = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.CHAT)) {
            try {
                messages.addAll(connector.channelHistory(channel, since, 50));
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        return result("messages", messages, errors);
    }

    public CorrelationReport correlateIncident(String service, Integer windowMinutes, String incidentId, String channel) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 90 : windowMinutes) * 60L);
        return correlation.correlate(service, since, until, incidentId, channel);
    }

    public Map<String, Object> kbSearch(String query, Integer limit) {
        List<KbHit> hits = knowledgeBase.search(query, limit == null ? 5 : limit);
        return Map.of("query", query, "embeddingProvider", knowledgeBase.embeddings().name(), "hits", hits);
    }

    public Map<String, Object> kbIngest() {
        int chunks = knowledgeBase.ingest();
        return Map.of("chunks", chunks, "embeddingProvider", knowledgeBase.embeddings().name(), "storeSize", knowledgeBase.size());
    }

    public RootCauseReport suggestRootCauses(String service, String incidentId, String context, Integer windowMinutes) {
        CorrelationReport report = correlateIncident(service, windowMinutes, incidentId, null);
        return analyzer.suggest(report, context);
    }

    public Map<String, Object> acknowledgeAlert(String provider, String alertId) {
        requireWrites();
        OpsConnector connector = requireConnector(provider);
        connector.acknowledgeAlert(alertId);
        return Map.of("ok", true, "action", "acknowledge_alert", "provider", provider, "alertId", alertId, "write", true);
    }

    public Map<String, Object> addIncidentNote(String provider, String incidentId, String note) {
        requireWrites();
        OpsConnector connector = requireConnector(provider);
        connector.addIncidentNote(incidentId, note);
        return Map.of("ok", true, "action", "add_incident_note", "provider", provider, "incidentId", incidentId, "write", true);
    }

    public Map<String, Object> commentOnTicket(String provider, String ticketId, String comment) {
        requireWrites();
        OpsConnector connector = requireConnector(provider);
        connector.commentOnTicket(ticketId, comment);
        return Map.of("ok", true, "action", "comment_on_ticket", "provider", provider, "ticketId", ticketId, "write", true);
    }

    public List<ChangeEvent> recentChanges(String service, Integer windowMinutes) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 180 : windowMinutes) * 60L);
        List<ChangeEvent> changes = new ArrayList<>();
        Queries.ChangeQuery query = new Queries.ChangeQuery(service, since, until);
        for (OpsConnector connector : registry.with(Capability.CHANGES)) {
            changes.addAll(connector.recentChanges(query));
        }
        return changes;
    }

    private void requireWrites() {
        if (!config.writesEnabled) {
            throw new IllegalStateException("Write tools are disabled. Set writesEnabled: true or ONCALL_LENS_WRITES_ENABLED=true.");
        }
    }

    private OpsConnector requireConnector(String provider) {
        Optional<OpsConnector> found = registry.find(provider);
        if (found.isEmpty()) {
            throw new IllegalArgumentException("Unknown or disabled provider: " + provider);
        }
        return found.get();
    }

    private static Map<String, Object> result(String key, Object value, List<String> errors) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(key, value);
        out.put("connectorErrors", errors);
        return out;
    }
}
