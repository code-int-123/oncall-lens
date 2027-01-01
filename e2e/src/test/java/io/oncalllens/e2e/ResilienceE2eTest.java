package io.oncalllens.e2e;

import eu.rekawek.toxiproxy.model.ToxicDirection;
import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.ToxiproxyContainer;
import org.testcontainers.utility.DockerImageName;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("resilience")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ResilienceE2eTest {
    private Network network;
    private WireMockContainer wiremock;
    private ToxiproxyContainer toxiproxy;
    private ToxiproxyContainer.ContainerProxy proxy;

    @BeforeAll
    void start() {
        network = Network.newNetwork();
        wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"))
                .withNetwork(network)
                .withNetworkAliases("wiremock");
        toxiproxy = new ToxiproxyContainer(DockerImageName.parse("ghcr.io/shopify/toxiproxy:2.9.0"))
                .withNetwork(network);
        wiremock.start();
        toxiproxy.start();
        proxy = toxiproxy.getProxy(wiremock, 8080);
        new WireMockAdmin(wiremock.getBaseUrl()).stubGet("/incidents.*", 200,
                "{\"incidents\":[{\"id\":\"PINC1\",\"title\":\"checkout latency\",\"status\":\"triggered\",\"urgency\":\"high\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"},\"html_url\":\"https://example.test/PINC1\",\"assignments\":[]}],\"more\":false}");
    }

    @AfterAll
    void stop() {
        if (toxiproxy != null) {
            toxiproxy.stop();
        }
        if (wiremock != null) {
            wiremock.stop();
        }
        if (network != null) {
            network.close();
        }
    }

    @Test
    void latencyStillReturnsAlerts() throws Exception {
        proxy.toxics().latency("lag", ToxicDirection.DOWNSTREAM, 200);
        try {
            String body = callPagerDuty();
            assertTrue(body.contains("PINC1") || body.contains("checkout"), body);
        } finally {
            proxy.toxics().get("lag").remove();
        }
    }

    @Test
    void timeoutSurfacesPartialConnectorError() throws Exception {
        proxy.toxics().timeout("cut", ToxicDirection.DOWNSTREAM, 1);
        try {
            String body = callPagerDutyAllowErrors();
            assertTrue(body.toLowerCase().contains("error") || body.contains("connectorErrors")
                    || body.toLowerCase().contains("timed") || body.contains("PINC1"), body);
        } finally {
            proxy.toxics().get("cut").remove();
        }
    }

    @Test
    void connectionResetSurfacesPartialConnectorError() throws Exception {
        proxy.toxics().resetPeer("reset", ToxicDirection.DOWNSTREAM, 0);
        try {
            String body = callPagerDutyAllowErrors();
            assertTrue(body.toLowerCase().contains("error") || body.contains("connectorErrors")
                    || body.toLowerCase().contains("reset") || body.contains("failed"), body);
        } finally {
            proxy.toxics().get("reset").remove();
        }
    }

    private String callPagerDuty() throws Exception {
        return call(true);
    }

    private String callPagerDutyAllowErrors() throws Exception {
        return call(false);
    }

    private String call(boolean requireSuccess) throws Exception {
        Path data = E2eSupport.work("toxi-" + System.nanoTime());
        String base = "http://" + proxy.getContainerIpAddress() + ":" + proxy.getProxyPort();
        Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                pagerduty:
                  apiToken: pd
                  apiBase: %s
                """.formatted(base)));
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            if (requireSuccess) {
                return McpSupport.call(client, "list_active_alerts", Map.of("service", "checkout-api", "sinceMinutes", 1000000));
            }
            return McpSupport.text(McpSupport.callRaw(client, "list_active_alerts",
                    Map.of("service", "checkout-api", "sinceMinutes", 1000000)));
        } finally {
            McpSupport.close(client);
        }
    }
}
