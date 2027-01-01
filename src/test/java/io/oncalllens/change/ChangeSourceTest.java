package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.change.ChangeModels.TraceDetail;
import io.oncalllens.change.ChangeModels.TraceSummary;
import io.oncalllens.config.AppConfig;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChangeSourceTest {
    private final Instant since = Instant.parse("2026-01-01T00:00:00Z");
    private final Instant until = Instant.parse("2026-01-02T00:00:00Z");

    @Test
    void kubernetesReadsEventsRolloutsAndOomKills() {
        FixtureTransport transport = new FixtureTransport()
                .onBody("GET", "/events", """
                        {"items":[{"metadata":{"name":"ev1","creationTimestamp":"2026-01-01T12:00:00Z"},
                          "involvedObject":{"name":"checkout-api-7d9f"},"reason":"BackOff",
                          "message":"Back-off restarting failed container","lastTimestamp":"2026-01-01T12:00:00Z",
                          "source":{"component":"kubelet"}}]}
                        """)
                .onBody("GET", "/deployments", """
                        {"items":[{"metadata":{"name":"checkout-api","labels":{"app":"checkout-api"},
                          "creationTimestamp":"2026-01-01T11:00:00Z"},
                          "spec":{"replicas":3,"template":{"spec":{"containers":[{"image":"checkout-api:2.14.0"}]}}},
                          "status":{"readyReplicas":2,"conditions":[{"lastUpdateTime":"2026-01-01T11:40:00Z"}]}}]}
                        """)
                .onBody("GET", "/replicasets", """
                        {"items":[{"metadata":{"name":"checkout-api-7d9f","creationTimestamp":"2026-01-01T11:45:00Z",
                          "annotations":{"deployment.kubernetes.io/revision":"42"},
                          "ownerReferences":[{"kind":"Deployment","name":"checkout-api"}],
                          "labels":{"app":"checkout-api"}},
                          "spec":{"template":{"spec":{"containers":[{"image":"checkout-api:2.14.0"}]}}}}]}
                        """)
                .onBody("GET", "/pods", """
                        {"items":[{"metadata":{"name":"checkout-api-7d9f-xk2","labels":{"app":"checkout-api"},
                          "creationTimestamp":"2026-01-01T11:45:00Z"},
                          "status":{"containerStatuses":[{"name":"checkout","restartCount":3,
                            "lastState":{"terminated":{"reason":"OOMKilled","finishedAt":"2026-01-01T11:50:00Z"}}}]}}]}
                        """);
        AppConfig.Kubernetes config = new AppConfig.Kubernetes();
        config.server = "https://k8s.examplecorp.com";
        config.token = "k8s-token";
        config.namespace = "prod";
        KubernetesChangeSource source = new KubernetesChangeSource(config, http(transport));
        List<ChangeRecord> changes = source.changes("checkout-api", since, until);
        assertTrue(changes.stream().anyMatch(item -> "k8s_event".equals(item.kind())));
        assertTrue(changes.stream().anyMatch(item -> "rollout".equals(item.kind()) && item.summary().contains("revision 42")));
        assertTrue(changes.stream().anyMatch(item -> "oomkill".equals(item.kind())));
        assertTrue(changes.stream().anyMatch(item -> "deployment".equals(item.kind())));
    }

    @Test
    void githubReadsDeploymentsReleasesPullsAndActions() {
        FixtureTransport transport = new FixtureTransport()
                .onBody("GET", "/deployments", """
                        [{"id":11,"ref":"2.14.0","environment":"production","description":"checkout-api",
                          "created_at":"2026-01-01T11:00:00Z","creator":{"login":"ci-bot"},"url":"https://api.github.com/d/11"}]
                        """)
                .onBody("GET", "/releases", """
                        [{"id":22,"tag_name":"v2.14.0","name":"checkout-api 2.14.0","published_at":"2026-01-01T10:50:00Z",
                          "author":{"login":"sam"},"html_url":"https://github.com/lumencart/checkout-api/releases/22"}]
                        """)
                .onBody("GET", "/pulls", """
                        [{"number":882,"title":"Reduce Redis pool","merged_at":"2026-01-01T10:40:00Z",
                          "user":{"login":"sam"},"html_url":"https://github.com/lumencart/checkout-api/pull/882","body":"maxTotal 8"}]
                        """)
                .onBody("GET", "/actions/runs", """
                        {"workflow_runs":[{"id":33,"name":"deploy","status":"completed","conclusion":"success",
                          "head_branch":"main","display_title":"checkout-api","updated_at":"2026-01-01T11:05:00Z",
                          "actor":{"login":"ci-bot"},"html_url":"https://github.com/lumencart/checkout-api/actions/33"}]}
                        """);
        AppConfig.GitHub config = new AppConfig.GitHub();
        config.token = "gh-token";
        config.owner = "lumencart";
        config.repo = "checkout-api";
        List<ChangeRecord> changes = new GitHubChangeSource(config, http(transport)).changes("checkout-api", since, until);
        assertEquals(4, changes.size());
        assertTrue(changes.stream().anyMatch(item -> "github_deployment".equals(item.kind())));
        assertTrue(changes.stream().anyMatch(item -> "github_release".equals(item.kind())));
        assertTrue(changes.stream().anyMatch(item -> "github_pr".equals(item.kind())));
        assertTrue(changes.stream().anyMatch(item -> "github_actions".equals(item.kind())));
    }

    @Test
    void argoCdReadsSyncAndHealthHistory() {
        FixtureTransport transport = new FixtureTransport().onBody("GET", "/api/v1/applications", """
                {"items":[{"metadata":{"name":"checkout-api"},
                  "spec":{"destination":{"namespace":"prod"}},
                  "status":{"reconciledAt":"2026-01-01T11:46:00Z","health":{"status":"Degraded"},"sync":{"status":"Synced"},
                    "history":[{"id":42,"revision":"2.14.0","deployedAt":"2026-01-01T11:45:00Z"}]}}]}
                """);
        AppConfig.ArgoCd config = new AppConfig.ArgoCd();
        config.url = "https://argocd.examplecorp.com";
        config.token = "argo-token";
        List<ChangeRecord> changes = new ArgoCdChangeSource(config, http(transport)).changes("checkout-api", since, until);
        assertTrue(changes.stream().anyMatch(item -> "argocd_sync".equals(item.kind())));
        assertTrue(changes.stream().anyMatch(item -> item.summary().contains("Degraded")));
    }

    @Test
    void cloudTrailLookupEventsUsesSigV4() {
        FixtureTransport transport = new FixtureTransport().onBody("POST", "cloudtrail.", """
                {"Events":[{"EventId":"evt-1","EventName":"UpdateService","EventTime":1767265200,
                  "Username":"ci-bot","Resources":[{"ResourceName":"checkout-api"}]}]}
                """);
        AppConfig.CloudTrail config = new AppConfig.CloudTrail();
        config.region = "us-east-1";
        config.accessKey = "AKIATEST";
        config.secretKey = "secret";
        List<ChangeRecord> changes = new CloudTrailChangeSource(config, http(transport)).changes("checkout-api", since, until);
        assertEquals(1, changes.size());
        assertTrue(changes.getFirst().summary().contains("UpdateService"));
        assertTrue(transport.lastHeaders().keySet().stream().anyMatch(key -> key.equalsIgnoreCase("Authorization")
                || key.equalsIgnoreCase("authorization")));
        assertTrue(transport.lastBody().contains("LookupAttributes") || transport.lastBody().contains("checkout-api"));
    }

    @Test
    void azureActivityLogReadsManagementEvents() {
        FixtureTransport transport = new FixtureTransport().onBody("GET", "Microsoft.Insights/eventtypes/management/values", """
                {"value":[{"eventDataId":"az-1","eventTimestamp":"2026-01-01T11:44:00Z","caller":"ci-bot",
                  "resourceId":"/subscriptions/sub/resourceGroups/prod/providers/Microsoft.Web/sites/checkout-api",
                  "operationName":{"localizedValue":"Restart Web App","value":"Microsoft.Web/sites/restart"},
                  "status":{"value":"Succeeded"}}]}
                """);
        AppConfig.AzureActivity config = new AppConfig.AzureActivity();
        config.subscriptionId = "sub";
        config.accessToken = "azure-token";
        List<ChangeRecord> changes = new AzureActivityChangeSource(config, http(transport)).changes("checkout-api", since, until);
        assertEquals(1, changes.size());
        assertTrue(changes.getFirst().summary().contains("Restart Web App"));
    }

    @Test
    void tempoSearchesTraceQlAndLoadsTraceById() {
        FixtureTransport transport = new FixtureTransport()
                .onBody("GET", "/api/search", """
                        {"traces":[{"traceID":"trc-1","rootServiceName":"checkout-api","rootTraceName":"POST /checkout",
                          "startTimeUnixNano":"1767265020000000000","durationMs":2840}]}
                        """)
                .onBody("GET", "/api/traces/trc-1", """
                        {"batches":[{"scopeSpans":[{"spans":[{"spanId":"s1","name":"POST /checkout"}]}]}]}
                        """);
        AppConfig.Tempo config = new AppConfig.Tempo();
        config.url = "https://tempo.examplecorp.com";
        TempoTraceSource source = new TempoTraceSource(config, http(transport));
        List<TraceSummary> traces = source.search("checkout-api", null, since, until, 10);
        assertEquals(1, traces.size());
        assertEquals("trc-1", traces.getFirst().traceId());
        assertTrue(transport.lastUrl().contains("/api/search"));
        TraceDetail detail = source.get("trc-1").orElseThrow();
        assertFalse(detail.spans().isEmpty());
    }

    @Test
    void tempoWindowedSearchKeepsTraceMissingFromBackendPoll() {
        FixtureTransport transport = new FixtureTransport()
                .onBody("GET", "start=", "{\"traces\":[]}")
                .onBody("GET", "/api/search", """
                        {"traces":[{"traceID":"trc-old","rootServiceName":"checkout-api","rootTraceName":"POST /checkout",
                          "startTimeUnixNano":"1767265020000000000","durationMs":2400}]}
                        """)
                .onBody("GET", "/api/traces/trc-old", """
                        {"batches":[{"scopeSpans":[{"spans":[{"spanId":"s1","name":"POST /checkout"}]}]}]}
                        """);
        AppConfig.Tempo config = new AppConfig.Tempo();
        config.url = "https://tempo.examplecorp.com";
        TempoTraceSource source = new TempoTraceSource(config, http(transport));
        List<TraceSummary> traces = source.search("checkout-api", null, since, until, 10);
        assertEquals(1, traces.size());
        assertEquals("trc-old", traces.getFirst().traceId());
        assertEquals(2400, traces.getFirst().durationMs());
    }

    @Test
    void jaegerSearchesAndLoadsTraceById() {
        FixtureTransport transport = new FixtureTransport()
                .onBody("GET", "/api/traces?service=", """
                        {"data":[{"traceID":"j-1","spans":[{"spanID":"s1","operationName":"authorize","startTime":1767265020000000,"duration":1910000,
                          "tags":[{"key":"error","value":true}]}]}]}
                        """)
                .onBody("GET", "/api/traces/j-1", """
                        {"data":[{"traceID":"j-1","spans":[{"spanID":"s1","operationName":"authorize","duration":1910000}]}]}
                        """);
        AppConfig.Jaeger config = new AppConfig.Jaeger();
        config.url = "https://jaeger.examplecorp.com";
        JaegerTraceSource source = new JaegerTraceSource(config, http(transport));
        List<TraceSummary> traces = source.search("checkout-api", null, since, until, 10);
        assertEquals(1, traces.size());
        assertTrue(traces.getFirst().error());
        assertFalse(source.get("j-1").orElseThrow().spans().isEmpty());
    }

    private static JsonHttp http(FixtureTransport transport) {
        return new JsonHttp(transport, new SecretRedactor());
    }
}
