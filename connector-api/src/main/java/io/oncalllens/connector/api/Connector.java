package io.oncalllens.connector.api;

import io.oncalllens.connector.api.model.CmdbCi;
import io.oncalllens.connector.api.spi.AlertSource;
import io.oncalllens.connector.api.spi.ChangeSource;
import io.oncalllens.connector.api.spi.ChatSource;
import io.oncalllens.connector.api.spi.ErrorSource;
import io.oncalllens.connector.api.spi.IncidentSource;
import io.oncalllens.connector.api.spi.KnowledgeSource;
import io.oncalllens.connector.api.spi.LogSource;
import io.oncalllens.connector.api.spi.MetricsSource;
import io.oncalllens.connector.api.spi.TicketSource;
import io.oncalllens.connector.api.spi.TraceSource;

import java.util.List;
import java.util.Set;

/**
 * Stable connector SPI. Implement the data kinds you support and leave the rest as defaults.
 * Write methods are invoked by the host only after write gating, audit, and approval.
 */
public interface Connector extends
        AlertSource,
        IncidentSource,
        ErrorSource,
        TicketSource,
        ChatSource,
        KnowledgeSource,
        MetricsSource,
        LogSource,
        TraceSource,
        ChangeSource {

    String id();

    String displayName();

    boolean enabled();

    Set<Capability> capabilities();

    default ConnectorDescriptor descriptor() {
        return new ConnectorDescriptor(
                id(),
                displayName(),
                "0.0.0",
                ConnectorApi.VERSION,
                capabilities(),
                configSchema(),
                "plugin");
    }

    default ConfigSchema configSchema() {
        return ConfigSchema.empty();
    }

    default Health health() {
        return enabled() ? Health.ok("enabled") : Health.down("disabled");
    }

    default List<CmdbCi> lookupCmdb(String query) {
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
