package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.change.ChangeModels.TraceDetail;
import io.oncalllens.change.ChangeModels.TraceSummary;
import io.oncalllens.connector.demo.DemoCatalog;

import java.time.Clock;
import java.util.List;
import java.util.Map;

/**
 * Invented LumenCart change and trace records for demo mode.
 */
public final class DemoChangeCatalog {
    private final DemoCatalog demo;

    public DemoChangeCatalog(Clock clock) {
        this.demo = new DemoCatalog(clock);
    }

    public List<ChangeRecord> changes() {
        return List.of(
                new ChangeRecord("k8s-rs-2140", "kubernetes", DemoCatalog.SERVICE, "rollout",
                        "ReplicaSet checkout-api-7d9f revision 42 image checkout-api:2.14.0",
                        demo.t(45), "kube-controller", "checkout-api"),
                new ChangeRecord("k8s-oom-12", "kubernetes", DemoCatalog.SERVICE, "oomkill",
                        "Pod checkout-api-7d9f-xk2 container checkout restarts=3 lastState=OOMKilled",
                        demo.t(36), "kubelet", "checkout-api-7d9f-xk2"),
                new ChangeRecord("gh-dep-2140", "github", DemoCatalog.SERVICE, "github_deployment",
                        "GitHub deployment of lumencart/checkout-api 2.14.0 to production",
                        demo.t(46), "ci-bot", "https://github.examplecorp.com/lumencart/checkout-api"),
                new ChangeRecord("gh-pr-882", "github", DemoCatalog.SERVICE, "github_pr",
                        "Merged PR #882 Reduce Redis pool maxTotal from 50 to 8",
                        demo.t(50), "sam", "https://github.examplecorp.com/lumencart/checkout-api/pull/882"),
                new ChangeRecord("argo-42", "argocd", DemoCatalog.SERVICE, "argocd_sync",
                        "Argo CD sync of checkout-api revision 2.14.0",
                        demo.t(45), "argocd", "2.14.0"),
                new ChangeRecord("ct-88", "cloudtrail", DemoCatalog.SERVICE, "cloudtrail",
                        "CloudTrail UpdateService on checkout-api",
                        demo.t(45), "ci-bot", "UpdateService"),
                new ChangeRecord("az-19", "azure-activity", DemoCatalog.SERVICE, "azure_activity",
                        "Azure Microsoft.Web/sites/restart (Succeeded) on checkout-api",
                        demo.t(44), "ci-bot@lumencart.example", "checkout-api")
        );
    }

    public List<TraceSummary> traces() {
        return List.of(
                new TraceSummary("trc-checkout-4821", "tempo", DemoCatalog.SERVICE, "POST /checkout",
                        demo.t(37), 2840, true, "trc-checkout-4821"),
                new TraceSummary("trc-checkout-4819", "jaeger", DemoCatalog.SERVICE, "PaymentAuthorizer.authorize",
                        demo.t(36), 1910, true, "trc-checkout-4819")
        );
    }

    public TraceDetail trace(String id) {
        return new TraceDetail(id, "tempo", List.of(
                Map.of("spanId", "s1", "parentSpanId", "", "service", DemoCatalog.SERVICE,
                        "name", "POST /checkout", "durationMs", 2840),
                Map.of("spanId", "s2", "parentSpanId", "s1", "service", "redis",
                        "name", "redis.GET cart", "durationMs", 410),
                Map.of("spanId", "s3", "parentSpanId", "s1", "service", "payments-api",
                        "name", "POST /authorize", "durationMs", 900)
        ), id);
    }
}
