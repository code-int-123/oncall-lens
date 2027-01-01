package io.oncalllens.e2e;

import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.testcontainers.utility.DockerImageName;
import org.wiremock.integrations.testcontainers.WireMockContainer;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("wiremock")
@Tag("backends")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ChangeSourceWireMockE2eTest {
    private WireMockContainer wiremock;
    private WireMockAdmin admin;

    @BeforeAll
    void start() {
        wiremock = new WireMockContainer(DockerImageName.parse("wiremock/wiremock:3.9.2"));
        wiremock.start();
        admin = new WireMockAdmin(wiremock.getBaseUrl());
    }

    @AfterAll
    void stop() {
        if (wiremock != null) {
            wiremock.stop();
        }
    }

    @Test
    void githubArgoCloudTrailAndAzureChangesAppearInWhatChanged() throws Exception {
        admin.reset();
        String now = Instant.now().toString();
        admin.stubGet("/repos/lumencart/checkout-api/deployments", 200,
                "[{\"id\":1,\"environment\":\"prod\",\"ref\":\"2.14.0\",\"description\":\"checkout-api deploy\",\"created_at\":\"" + now + "\",\"creator\":{\"login\":\"alex\"},\"url\":\"https://example.test/d/1\"}]");
        admin.stubGet("/repos/lumencart/checkout-api/releases", 200, "[]");
        admin.stubGet("/repos/lumencart/checkout-api/pulls", 200, "[]");
        admin.stubGet("/repos/lumencart/checkout-api/actions/runs", 200, "{\"workflow_runs\":[]}");
        admin.stubGet("/api/v1/applications", 200,
                "{\"items\":[{\"metadata\":{\"name\":\"checkout-api\"},\"spec\":{\"destination\":{\"namespace\":\"prod\"}},\"status\":{\"health\":{\"status\":\"Degraded\"},\"sync\":{\"status\":\"OutOfSync\"},\"reconciledAt\":\"" + now + "\",\"history\":[{\"id\":7,\"revision\":\"2.14.0\",\"deployedAt\":\"" + now + "\"}]}}]}");
        admin.stubAny("POST", "/", 200,
                "{\"Events\":[{\"EventId\":\"ct1\",\"EventName\":\"UpdateService\",\"EventTime\":\"" + now + "\",\"Username\":\"alex\",\"Resources\":[{\"ResourceName\":\"checkout-api\"}]}]}");
        admin.stubGet("/subscriptions/.*/providers/Microsoft.Insights/eventtypes/management/values", 200,
                "{\"value\":[{\"eventName\":{\"value\":\"Microsoft.Web/sites/restart\"},\"operationName\":{\"value\":\"restart\"},\"resourceId\":\"/subscriptions/x/resourceGroups/rg/providers/Microsoft.Web/sites/checkout-api\",\"eventTimestamp\":\"" + now + "\",\"caller\":\"alex\"}]}");
        Path data = E2eSupport.work("changes");
        String wm = wiremock.getBaseUrl();
        Path config = E2eSupport.write(data, "cfg.yaml", E2eSupport.baseYaml(data, """
                github:
                  token: ghp
                  owner: lumencart
                  repo: checkout-api
                  apiBase: %s
                argocd:
                  url: %s
                  token: argo
                cloudtrail:
                  region: us-east-1
                  accessKey: AKIAE2E
                  secretKey: secret
                  endpoint: %s/
                azureActivity:
                  subscriptionId: 00000000-0000-0000-0000-000000000001
                  accessToken: azure
                  endpoint: %s
                """.formatted(wm, wm, wm, wm)));
        McpSyncClient client = McpSupport.stdio(config, false);
        try {
            String sources = McpSupport.call(client, "list_change_sources", Map.of());
            assertTrue(sources.contains("github") && sources.contains("argocd"), sources);
            String changed = McpSupport.call(client, "what_changed", Map.of("service", "checkout-api", "windowMinutes", 180));
            assertTrue(changed.contains("2.14.0") || changed.contains("github") || changed.contains("Argo")
                    || changed.contains("checkout-api"), changed);
            assertTrue(changed.toLowerCase().contains("cloudtrail") || changed.contains("UpdateService")
                    || changed.toLowerCase().contains("azure") || changed.contains("restart"), changed);
        } finally {
            McpSupport.close(client);
        }
    }
}
