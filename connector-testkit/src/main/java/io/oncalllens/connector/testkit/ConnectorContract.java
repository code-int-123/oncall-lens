package io.oncalllens.connector.testkit;

import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.api.Connector;
import io.oncalllens.connector.api.ConnectorApi;
import io.oncalllens.connector.api.Health;
import io.oncalllens.connector.api.Queries;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract tests any connector can extend. Subclasses supply the connector under test.
 */
public abstract class ConnectorContract {
    protected abstract Connector connector();

    @Test
    void descriptorIsCompatibleAndNamed() {
        Connector connector = connector();
        assertNotNull(connector.id());
        assertFalse(connector.id().isBlank());
        assertNotNull(connector.displayName());
        assertTrue(ConnectorApi.compatible(connector.descriptor().apiVersion()));
        assertNotNull(connector.capabilities());
    }

    @Test
    void healthCheckReturnsAStatus() {
        Health health = connector().health();
        assertNotNull(health);
        assertNotNull(health.status());
    }

    @Test
    void configSchemaValidatesDeclaredFields() {
        Connector connector = connector();
        assertNotNull(connector.configSchema());
        assertNotNull(connector.configSchema().validate(Map.of()));
    }

    @Test
    void undeclaredReadsReturnEmptyRatherThanNull() {
        Connector connector = connector();
        if (!connector.capabilities().contains(Capability.ALERTS)) {
            assertTrue(connector.listAlerts(Queries.AlertQuery.defaults()).isEmpty());
        } else {
            assertNotNull(connector.listAlerts(Queries.AlertQuery.defaults()));
        }
        if (!connector.capabilities().contains(Capability.TICKETS)) {
            assertTrue(connector.searchTickets(new Queries.TicketQuery("x", null, null, null, 10)).isEmpty());
        }
        if (!connector.capabilities().contains(Capability.KNOWLEDGE)) {
            assertTrue(connector.fetchKnowledge().isEmpty());
        }
        if (!connector.capabilities().contains(Capability.TRACES)) {
            assertTrue(connector.searchTraces(new Queries.TraceQuery(null, null, null, null, 5)).isEmpty());
        }
    }
}
