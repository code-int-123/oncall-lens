package io.oncalllens.connector.plugin;

import io.oncalllens.connector.api.ConnectorContext;

import java.time.Clock;
import java.util.Map;

public record MapConnectorContext(String connectorId, Map<String, String> config, Clock clock) implements ConnectorContext {
    public MapConnectorContext {
        config = config == null ? Map.of() : Map.copyOf(config);
        clock = clock == null ? Clock.systemUTC() : clock;
    }
}
