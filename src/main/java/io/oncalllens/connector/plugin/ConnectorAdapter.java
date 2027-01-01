package io.oncalllens.connector.plugin;

import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.api.ConfigSchema;
import io.oncalllens.connector.api.Connector;
import io.oncalllens.connector.api.ConnectorDescriptor;
import io.oncalllens.connector.api.Health;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.connector.api.model.CmdbCi;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.KbDocument;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.MetricSnapshot;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.api.model.TraceEvent;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Adapts a plugin {@link Connector} that does not implement the host {@link OpsConnector} marker. */
public final class ConnectorAdapter implements OpsConnector {
    private final Connector delegate;

    public ConnectorAdapter(Connector delegate) {
        this.delegate = delegate;
    }

    @Override public String id() { return delegate.id(); }
    @Override public String displayName() { return delegate.displayName(); }
    @Override public boolean enabled() { return delegate.enabled(); }
    @Override public Set<Capability> capabilities() { return delegate.capabilities(); }
    @Override public ConnectorDescriptor descriptor() { return delegate.descriptor(); }
    @Override public ConfigSchema configSchema() { return delegate.configSchema(); }
    @Override public Health health() { return delegate.health(); }
    @Override public List<Alert> listAlerts(Queries.AlertQuery query) { return delegate.listAlerts(query); }
    @Override public Optional<Incident> getIncident(String id) { return delegate.getIncident(id); }
    @Override public List<Incident> listIncidents(Queries.AlertQuery query) { return delegate.listIncidents(query); }
    @Override public List<Ticket> searchTickets(Queries.TicketQuery query) { return delegate.searchTickets(query); }
    @Override public List<ErrorIssue> recentErrors(Queries.ErrorQuery query) { return delegate.recentErrors(query); }
    @Override public List<LogLine> recentLogs(Queries.ErrorQuery query) { return delegate.recentLogs(query); }
    @Override public Optional<MetricSnapshot> metricsSnapshot(Queries.MetricQuery query) { return delegate.metricsSnapshot(query); }
    @Override public List<ChangeEvent> recentChanges(Queries.ChangeQuery query) { return delegate.recentChanges(query); }
    @Override public List<CmdbCi> lookupCmdb(String query) { return delegate.lookupCmdb(query); }
    @Override public List<ChatMessage> channelHistory(String channel, Instant since, int limit) {
        return delegate.channelHistory(channel, since, limit);
    }
    @Override public List<KbDocument> fetchKnowledge() { return delegate.fetchKnowledge(); }
    @Override public List<TraceEvent> searchTraces(Queries.TraceQuery query) { return delegate.searchTraces(query); }
    @Override public Optional<TraceEvent> getTrace(String traceId) { return delegate.getTrace(traceId); }
    @Override public void acknowledgeAlert(String alertId) { delegate.acknowledgeAlert(alertId); }
    @Override public void addIncidentNote(String incidentId, String note) { delegate.addIncidentNote(incidentId, note); }
    @Override public void commentOnTicket(String ticketId, String comment) { delegate.commentOnTicket(ticketId, comment); }
    @Override public void publishReport(String target, String title, String body) { delegate.publishReport(target, title, body); }
}
