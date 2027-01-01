package io.oncalllens.connector.plugin;

import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.api.ConfigSchema;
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
import io.oncalllens.security.PiiRedactor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Host wrapper around plugin, YAML, and MCP-proxy connectors.
 * Reads stay on the normal MCP path, which applies PII redaction, KB team ACL, and audit.
 * Writes require {@link WriteGate}, which only approved host write tools open.
 */
public final class GuardedConnector implements OpsConnector {
    private static final int MAX_ITEMS = 1_000;
    private static final int MAX_TEXT = 8_000;
    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread thread = new Thread(r, "plugin-call");
        thread.setDaemon(true);
        return thread;
    });

    private final OpsConnector delegate;
    private final PiiRedactor pii;

    public GuardedConnector(OpsConnector delegate, PiiRedactor pii) {
        this.delegate = delegate;
        this.pii = pii;
    }

    public OpsConnector delegate() {
        return delegate;
    }

    @Override public String id() { return delegate.id(); }
    @Override public String displayName() { return delegate.displayName(); }
    @Override public boolean enabled() { return delegate.enabled(); }
    @Override public Set<Capability> capabilities() { return delegate.capabilities(); }
    @Override public ConnectorDescriptor descriptor() { return delegate.descriptor(); }
    @Override public ConfigSchema configSchema() { return delegate.configSchema(); }

    @Override
    public Health health() {
        try {
            return delegate.health();
        } catch (RuntimeException e) {
            return Health.down(redact(e.getMessage()));
        }
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        return bound(call(() -> delegate.listAlerts(query))).stream().map(this::redact).toList();
    }

    @Override
    public Optional<Incident> getIncident(String id) {
        return call(() -> delegate.getIncident(id)).map(this::redact);
    }

    @Override
    public List<Incident> listIncidents(Queries.AlertQuery query) {
        return bound(call(() -> delegate.listIncidents(query))).stream().map(this::redact).toList();
    }

    @Override
    public List<Ticket> searchTickets(Queries.TicketQuery query) {
        return bound(call(() -> delegate.searchTickets(query))).stream().map(this::redact).toList();
    }

    @Override
    public List<ErrorIssue> recentErrors(Queries.ErrorQuery query) {
        return bound(call(() -> delegate.recentErrors(query))).stream().map(this::redact).toList();
    }

    @Override
    public List<LogLine> recentLogs(Queries.ErrorQuery query) {
        return bound(call(() -> delegate.recentLogs(query))).stream().map(this::redact).toList();
    }

    @Override
    public Optional<MetricSnapshot> metricsSnapshot(Queries.MetricQuery query) {
        return call(() -> delegate.metricsSnapshot(query)).map(snapshot -> new MetricSnapshot(
                snapshot.service(), snapshot.provider(), snapshot.windowStart(), snapshot.windowEnd(),
                snapshot.points(), redact(snapshot.summary())));
    }

    @Override
    public List<ChangeEvent> recentChanges(Queries.ChangeQuery query) {
        return bound(call(() -> delegate.recentChanges(query))).stream().map(this::redact).toList();
    }

    @Override
    public List<CmdbCi> lookupCmdb(String query) {
        return bound(call(() -> delegate.lookupCmdb(query))).stream().map(this::redact).toList();
    }

    @Override
    public List<ChatMessage> channelHistory(String channel, Instant since, int limit) {
        return bound(call(() -> delegate.channelHistory(channel, since, limit))).stream().map(this::redact).toList();
    }

    @Override
    public List<KbDocument> fetchKnowledge() {
        return bound(call(() -> delegate.fetchKnowledge())).stream().map(this::redact).toList();
    }

    @Override
    public List<TraceEvent> searchTraces(Queries.TraceQuery query) {
        return bound(call(() -> delegate.searchTraces(query))).stream().map(this::redact).toList();
    }

    @Override
    public Optional<TraceEvent> getTrace(String traceId) {
        return call(() -> delegate.getTrace(traceId)).map(this::redact);
    }

    @Override
    public void acknowledgeAlert(String alertId) {
        WriteGate.require("acknowledge");
        delegate.acknowledgeAlert(alertId);
    }

    @Override
    public void addIncidentNote(String incidentId, String note) {
        WriteGate.require("incident note");
        delegate.addIncidentNote(incidentId, note);
    }

    @Override
    public void commentOnTicket(String ticketId, String comment) {
        WriteGate.require("ticket comment");
        delegate.commentOnTicket(ticketId, comment);
    }

    @Override
    public void publishReport(String target, String title, String body) {
        WriteGate.require("report publish");
        delegate.publishReport(target, title, body);
    }

    private Alert redact(Alert alert) {
        return new Alert(alert.id(), alert.provider(), redact(alert.title()), alert.service(), alert.severity(),
                alert.status(), alert.startedAt(), alert.url(), alert.labels());
    }

    private Incident redact(Incident incident) {
        return new Incident(incident.id(), incident.provider(), redact(incident.title()), incident.service(),
                incident.severity(), incident.status(), incident.startedAt(), incident.responders(),
                incident.notes() == null ? List.of() : incident.notes().stream().map(this::redact).toList(),
                incident.timeline(), incident.url());
    }

    private Ticket redact(Ticket ticket) {
        return new Ticket(ticket.id(), ticket.provider(), redact(ticket.title()), ticket.status(), ticket.service(),
                ticket.priority(), ticket.updatedAt(), ticket.url(), redact(ticket.snippet()));
    }

    private ErrorIssue redact(ErrorIssue issue) {
        return new ErrorIssue(issue.id(), issue.provider(), redact(issue.title()), issue.service(), issue.culprit(),
                issue.count(), issue.lastSeen(), issue.url(), redact(issue.sample()));
    }

    private LogLine redact(LogLine line) {
        return new LogLine(line.at(), line.service(), line.level(), redact(line.message()), line.provider());
    }

    private ChangeEvent redact(ChangeEvent event) {
        return new ChangeEvent(event.id(), event.provider(), event.service(), event.kind(), redact(event.summary()),
                event.at(), event.actor());
    }

    private CmdbCi redact(CmdbCi ci) {
        return new CmdbCi(ci.id(), ci.name(), ci.sysClassName(), ci.operationalStatus(), redact(ci.shortDescription()),
                ci.ipAddress(), ci.fqdn(), ci.provider());
    }

    private ChatMessage redact(ChatMessage message) {
        return new ChatMessage(message.at(), message.channel(), message.user(), redact(message.text()));
    }

    private KbDocument redact(KbDocument doc) {
        return new KbDocument(doc.id(), doc.source(), redact(doc.title()), doc.path(), redact(doc.text()), doc.allowedTeams());
    }

    private TraceEvent redact(TraceEvent trace) {
        return new TraceEvent(trace.traceId(), trace.provider(), trace.service(), redact(trace.name()),
                trace.startedAt(), trace.durationMs(), trace.error(), trace.ref());
    }

    private String redact(String value) {
        if (value == null || pii == null) {
            return value;
        }
        String redacted = pii.redact(value);
        if (redacted != null && redacted.length() > MAX_TEXT) {
            return redacted.substring(0, MAX_TEXT);
        }
        return redacted;
    }

    private static <T> List<T> bound(List<T> items) {
        if (items == null) {
            return List.of();
        }
        return items.size() <= MAX_ITEMS ? items : items.subList(0, MAX_ITEMS);
    }

    private <T> T call(Callable<T> action) {
        Future<T> future = POOL.submit(action);
        try {
            return future.get(timeoutSeconds(), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new io.oncalllens.http.ConnectorException("Plugin " + delegate.id() + " timed out");
        } catch (Exception e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new io.oncalllens.http.ConnectorException("Plugin " + delegate.id() + " failed: " + cause.getMessage(), cause);
        }
    }

    static long timeoutSeconds() {
        String raw = System.getenv("ONCALL_LENS_PLUGIN_TIMEOUT_SECONDS");
        if (raw == null || raw.isBlank()) {
            return 30;
        }
        try {
            return Math.max(1, Long.parseLong(raw.trim()));
        } catch (NumberFormatException e) {
            return 30;
        }
    }
}
