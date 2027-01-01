package io.oncalllens.examples.sample;

import io.oncalllens.connector.api.Connector;
import io.oncalllens.connector.testkit.ConnectorContract;

import java.time.Clock;
import java.util.Map;

class SampleConnectorContractTest extends ConnectorContract {
    @Override
    protected Connector connector() {
        return new SampleConnector(new io.oncalllens.connector.api.ConnectorContext() {
            @Override public String connectorId() { return "sample"; }
            @Override public Map<String, String> config() { return Map.of(); }
            @Override public Clock clock() { return Clock.systemUTC(); }
        });
    }
}
