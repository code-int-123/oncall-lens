package io.oncalllens.connector.demo;

import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.CmdbCi;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.MetricSnapshot;
import io.oncalllens.connector.api.model.Ticket;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

public final class DemoConnector implements OpsConnector {
    private final DemoCatalog catalog;
    private final CopyOnWriteArrayList<String> notes = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<String> comments = new CopyOnWriteArrayList<>();
    private volatile boolean acknowledged;

    public DemoConnector(Clock clock) {
        this.catalog = new DemoCatalog(clock);
    }

    public DemoCatalog catalog() {
        return catalog;
    }

    @Override
    public String id() {
        return "demo";
    }

    @Override
    public String displayName() {
        return "Demo (LumenCart sample data)";
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public Set<Capability> capabilities() {
        return EnumSet.allOf(Capability.class);
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        return catalog.alerts().stream()
                .map(this::withAck)
                .filter(a -> Filters.alertMatches(a, query))
                .limit(query == null || query.limit() <= 0 ? 50 : query.limit())
                .toList();
    }

    @Override
    public Optional<Incident> getIncident(String id) {
        if (id == null) {
            return Optional.empty();
        }
        if (id.equalsIgnoreCase(DemoCatalog.INCIDENT_ID) || id.equalsIgnoreCase("PD-4821") || id.equals("4821")) {
            Incident base = catalog.incident();
            List<String> merged = new ArrayList<>(base.notes());
            merged.addAll(notes);
            String status = acknowledged ? "acknowledged" : base.status();
            return Optional.of(new Incident(base.id(), base.provider(), base.title(), base.service(), base.severity(),
                    status, base.startedAt(), base.responders(), merged, base.timeline(), base.url()));
        }
        return Optional.empty();
    }

    @Override
    public List<Incident> listIncidents(Queries.AlertQuery query) {
        return getIncident(DemoCatalog.INCIDENT_ID).stream()
                .filter(i -> query == null || Filters.serviceMatches(i.service(), query.service()))
                .toList();
    }

    @Override
    public List<Ticket> searchTickets(Queries.TicketQuery query) {
        return catalog.tickets().stream()
                .filter(t -> Filters.ticketMatches(t, query))
                .limit(query == null || query.limit() <= 0 ? 50 : query.limit())
                .toList();
    }

    @Override
    public List<ErrorIssue> recentErrors(Queries.ErrorQuery query) {
        return catalog.errors().stream()
                .filter(e -> query == null || Filters.serviceMatches(e.service(), query.service())
                        || Filters.serviceMatches(e.title(), query.service()))
                .filter(e -> query == null || Filters.inWindow(e.lastSeen(), query.since(), query.until()))
                .toList();
    }

    @Override
    public List<LogLine> recentLogs(Queries.ErrorQuery query) {
        return catalog.logs().stream()
                .filter(l -> query == null || Filters.serviceMatches(l.service(), query.service()))
                .filter(l -> query == null || Filters.inWindow(l.at(), query.since(), query.until()))
                .toList();
    }

    @Override
    public Optional<MetricSnapshot> metricsSnapshot(Queries.MetricQuery query) {
        if (query != null && query.service() != null && !Filters.serviceMatches(DemoCatalog.SERVICE, query.service())
                && !Filters.serviceMatches("payments-api", query.service())) {
            return Optional.empty();
        }
        return Optional.of(catalog.checkoutMetrics());
    }

    @Override
    public List<ChangeEvent> recentChanges(Queries.ChangeQuery query) {
        return catalog.changes().stream()
                .filter(c -> query == null || Filters.serviceMatches(c.service(), query.service()))
                .filter(c -> query == null || Filters.inWindow(c.at(), query.since(), query.until()))
                .toList();
    }

    @Override
    public List<CmdbCi> lookupCmdb(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String needle = query.toLowerCase();
        return catalog.cmdb().stream()
                .filter(ci -> ci.name().toLowerCase().contains(needle)
                        || ci.id().equalsIgnoreCase(query)
                        || (ci.fqdn() != null && ci.fqdn().toLowerCase().contains(needle)))
                .toList();
    }

    @Override
    public List<ChatMessage> channelHistory(String channel, Instant since, int limit) {
        String wanted = channel == null || channel.isBlank() ? DemoCatalog.CHANNEL : channel.replace("#", "");
        return catalog.chat().stream()
                .filter(m -> m.channel().equalsIgnoreCase(wanted) || wanted.equalsIgnoreCase("inc-4821"))
                .filter(m -> since == null || !m.at().isBefore(since))
                .limit(limit <= 0 ? 50 : limit)
                .toList();
    }

    @Override
    public void acknowledgeAlert(String alertId) {
        acknowledged = true;
    }

    @Override
    public void addIncidentNote(String incidentId, String note) {
        notes.add(note);
    }

    @Override
    public void commentOnTicket(String ticketId, String comment) {
        comments.add(ticketId + ": " + comment);
    }

    private Alert withAck(Alert alert) {
        if (acknowledged && "PD-4821".equals(alert.id())) {
            return new Alert(alert.id(), alert.provider(), alert.title(), alert.service(), alert.severity(),
                    "acknowledged", alert.startedAt(), alert.url(), alert.labels());
        }
        return alert;
    }
}
