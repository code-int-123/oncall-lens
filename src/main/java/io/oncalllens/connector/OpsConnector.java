package io.oncalllens.connector;

import io.oncalllens.connector.api.Connector;
import io.oncalllens.connector.api.Health;
import io.oncalllens.http.ConnectorException;

/**
 * Host-facing connector. Built-in connectors, YAML connectors, MCP proxies, and
 * plugins all implement the same {@link Connector} SPI.
 */
public interface OpsConnector extends Connector {
    /** Makes one small read-only request and throws if the address or credentials do not work. */
    default void probe() {
        Health health = health();
        if (!health.ok()) {
            throw new ConnectorException(health.message());
        }
        // These are the default answers of a connector that has no health check of its own.
        if (health.message().equals("enabled") || health.message().equals("configured")) {
            throw new UnsupportedOperationException("no connection test");
        }
    }
}
