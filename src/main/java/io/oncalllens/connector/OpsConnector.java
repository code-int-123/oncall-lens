package io.oncalllens.connector;

import io.oncalllens.model.Models.Alert;
import io.oncalllens.model.Models.ChangeEvent;
import io.oncalllens.model.Models.CmdbCi;
import io.oncalllens.model.Models.ChatMessage;
import io.oncalllens.model.Models.ErrorIssue;
import io.oncalllens.model.Models.Incident;
import io.oncalllens.model.Models.KbDocument;
import io.oncalllens.model.Models.LogLine;
import io.oncalllens.model.Models.MetricSnapshot;
import io.oncalllens.model.Models.Ticket;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Provider interface for ops tools. New connectors implement the capabilities
 * they support and leave the rest as empty defaults.
 */
public interface OpsConnector {
    String id();

    String displayName();

    boolean enabled();

    Set<Capability> capabilities();

    default List<Alert> listAlerts(Queries.AlertQuery query) {
        return List.of();
    }

    default Optional<Incident> getIncident(String id) {
        return Optional.empty();
    }

    default List<Incident> listIncidents(Queries.AlertQuery query) {
        return List.of();
    }

    default List<Ticket> searchTickets(Queries.TicketQuery query) {
        return List.of();
    }

    default List<ErrorIssue> recentErrors(Queries.ErrorQuery query) {
        return List.of();
    }

    default List<LogLine> recentLogs(Queries.ErrorQuery query) {
        return List.of();
    }

    default Optional<MetricSnapshot> metricsSnapshot(Queries.MetricQuery query) {
        return Optional.empty();
    }

    default List<ChangeEvent> recentChanges(Queries.ChangeQuery query) {
        return List.of();
    }

    default List<CmdbCi> lookupCmdb(String query) {
        return List.of();
    }

    default List<ChatMessage> channelHistory(String channel, Instant since, int limit) {
        return List.of();
    }

    default List<KbDocument> fetchKnowledge() {
        return List.of();
    }

    default void acknowledgeAlert(String alertId) {
        throw new UnsupportedOperationException(displayName() + " does not support acknowledge");
    }

    default void addIncidentNote(String incidentId, String note) {
        throw new UnsupportedOperationException(displayName() + " does not support notes");
    }

    default void commentOnTicket(String ticketId, String comment) {
        throw new UnsupportedOperationException(displayName() + " does not support ticket comments");
    }

    default void publishReport(String target, String title, String body) {
        throw new UnsupportedOperationException(displayName() + " does not support report publishing");
    }
}
