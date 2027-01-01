package ${package};

import io.oncalllens.connector.api.Connector;
import io.oncalllens.connector.api.ConnectorApi;
import io.oncalllens.connector.api.ConnectorContext;
import io.oncalllens.connector.api.ConnectorProvider;

import java.util.List;

public class ExampleConnectorProvider implements ConnectorProvider {
    @Override
    public String apiVersion() {
        return ConnectorApi.VERSION;
    }

    @Override
    public List<Connector> create(ConnectorContext context) {
        return List.of(new ExampleConnector(context));
    }
}
