package io.oncalllens.connector;

import io.oncalllens.connector.api.Connector;

/**
 * Host-facing connector. Built-in connectors, YAML connectors, MCP proxies, and
 * plugins all implement the same {@link Connector} SPI.
 */
public interface OpsConnector extends Connector {
}
