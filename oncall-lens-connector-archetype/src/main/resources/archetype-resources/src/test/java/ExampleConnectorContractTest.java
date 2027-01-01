package ${package};

import io.oncalllens.connector.api.Connector;
import io.oncalllens.connector.api.ConnectorContext;
import io.oncalllens.connector.testkit.ConnectorContract;

import java.time.Clock;
import java.util.Map;

public class ExampleConnectorContractTest extends ConnectorContract {
    @Override
    protected Connector connector() {
        return new ExampleConnector(new ConnectorContext() {
            @Override public String connectorId() { return "${connectorId}"; }
            @Override public Map<String, String> config() { return Map.of(); }
            @Override public Clock clock() { return Clock.systemUTC(); }
        });
    }
}
