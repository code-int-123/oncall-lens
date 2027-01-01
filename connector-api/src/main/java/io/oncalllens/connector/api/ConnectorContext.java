package io.oncalllens.connector.api;

import java.time.Clock;
import java.util.Map;

/**
 * Host-provided context for a connector instance. Plugins must not assume any other host classes are visible.
 */
public interface ConnectorContext {
    String connectorId();

    Map<String, String> config();

    Clock clock();

    default String require(String key) {
        String value = config().get(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("missing config '" + key + "' for connector " + connectorId());
        }
        return value;
    }

    default String optional(String key, String fallback) {
        String value = config().get(key);
        return value == null || value.isBlank() ? fallback : value;
    }
}
