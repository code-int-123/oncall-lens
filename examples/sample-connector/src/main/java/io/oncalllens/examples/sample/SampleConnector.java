package io.oncalllens.examples.sample;

import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.api.ConfigField;
import io.oncalllens.connector.api.ConfigSchema;
import io.oncalllens.connector.api.Connector;
import io.oncalllens.connector.api.ConnectorContext;
import io.oncalllens.connector.api.ConnectorDescriptor;
import io.oncalllens.connector.api.Health;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.KbDocument;
import io.oncalllens.connector.api.model.Ticket;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Invented sample connector. It returns local data and never calls a vendor API.
 */
public final class SampleConnector implements Connector {
    private final ConnectorContext context;

    public SampleConnector(ConnectorContext context) {
        this.context = context;
    }

    @Override public String id() { return "sample"; }
    @Override public String displayName() { return "Sample connector"; }
    @Override public boolean enabled() { return true; }

    @Override
    public Set<Capability> capabilities() {
        return EnumSet.of(Capability.ALERTS, Capability.INCIDENTS, Capability.TICKETS, Capability.KNOWLEDGE,
                Capability.WRITE_ACK, Capability.WRITE_NOTE);
    }

    @Override
    public ConfigSchema configSchema() {
        return ConfigSchema.of(ConfigField.optional("service", "Service name reported on sample records", "checkout-api"));
    }

    @Override
    public ConnectorDescriptor descriptor() {
        return new ConnectorDescriptor(id(), displayName(), "0.6.0", "1.0.0", capabilities(), configSchema(), "plugin");
    }

    @Override
    public Health health() {
        return Health.ok("sample data ready");
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        return List.of(alert());
    }

    @Override
    public Optional<Incident> getIncident(String id) {
        if (id == null || "SAMPLE-1".equals(id) || "INC-SAMPLE".equals(id)) {
            return Optional.of(incident());
        }
        return Optional.empty();
    }

    @Override
    public List<Incident> listIncidents(Queries.AlertQuery query) {
        return List.of(incident());
    }

    @Override
    public List<Ticket> searchTickets(Queries.TicketQuery query) {
        return List.of(new Ticket("SAMPLE-T1", id(), "Sample checkout ticket", "open", service(), "high",
                context.clock().instant(), "https://example.test/tickets/SAMPLE-T1", "Invented sample ticket"));
    }

    @Override
    public void acknowledgeAlert(String alertId) {
        if (alertId == null || alertId.isBlank() || (!"SAMPLE-1".equals(alertId) && !"INC-SAMPLE".equals(alertId))) {
            throw new IllegalArgumentException("Unknown sample alert: " + alertId);
        }
    }

    @Override
    public void addIncidentNote(String incidentId, String note) {
        if (incidentId == null || incidentId.isBlank() || (!"SAMPLE-1".equals(incidentId) && !"INC-SAMPLE".equals(incidentId))) {
            throw new IllegalArgumentException("Unknown sample incident: " + incidentId);
        }
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("note is required");
        }
    }

    @Override
    public List<KbDocument> fetchKnowledge() {
        return List.of(new KbDocument("sample-kb", id(), "Sample connector runbook", "sample/runbook.md",
                "If the sample connector alert fires, check checkout-api latency.", List.of("sre")));
    }

    private Alert alert() {
        return new Alert("SAMPLE-1", id(), "Sample checkout latency", service(), "warning", "firing",
                context.clock().instant(), "https://example.test/alerts/SAMPLE-1", Map.of("source", "sample"));
    }

    private Incident incident() {
        Instant at = context.clock().instant();
        return new Incident("INC-SAMPLE", id(), "Sample checkout latency", service(), "warning", "open",
                at, List.of("sample-bot"), List.of("Invented sample incident"), List.of(),
                "https://example.test/incidents/INC-SAMPLE");
    }

    private String service() {
        return context.optional("service", "checkout-api");
    }
}
