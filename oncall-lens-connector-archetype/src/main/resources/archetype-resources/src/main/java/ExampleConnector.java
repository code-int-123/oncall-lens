package ${package};

import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.api.ConfigField;
import io.oncalllens.connector.api.ConfigSchema;
import io.oncalllens.connector.api.Connector;
import io.oncalllens.connector.api.ConnectorContext;
import io.oncalllens.connector.api.Health;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ExampleConnector implements Connector {
    private final ConnectorContext context;

    public ExampleConnector(ConnectorContext context) {
        this.context = context;
    }

    @Override public String id() { return "${connectorId}"; }
    @Override public String displayName() { return "${connectorId} connector"; }
    @Override public boolean enabled() { return true; }

    @Override
    public Set<Capability> capabilities() {
        return EnumSet.of(Capability.ALERTS);
    }

    @Override
    public ConfigSchema configSchema() {
        return ConfigSchema.of(ConfigField.optional("service", "Default service name", "checkout-api"));
    }

    @Override
    public Health health() {
        return Health.ok("ready");
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        String service = context.optional("service", "checkout-api");
        return List.of(new Alert("${connectorId}-1", id(), "Example alert", service, "warning", "firing",
                context.clock().instant(), "", Map.of()));
    }
}
