package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ArgoCdChangeSource implements ChangeSource {
    private final AppConfig.ArgoCd config;
    private final JsonHttp http;

    public ArgoCdChangeSource(AppConfig.ArgoCd config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String name() { return "argocd"; }
    @Override public String type() { return "argocd"; }
    @Override public boolean enabled() { return AppConfig.notBlank(config.url) && AppConfig.notBlank(config.token); }

    @Override
    public List<ChangeRecord> changes(String service, Instant since, Instant until) {
        JsonNode root = http.get(base() + "/api/v1/applications", headers());
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode app : Jsons.array(root, "items")) {
            String appName = Jsons.text(app.path("metadata"), "name");
            if (!ChangeSupport.matches(service, appName, Jsons.text(app.path("spec").path("destination"), "namespace"))) {
                continue;
            }
            JsonNode status = app.path("status");
            String health = Jsons.text(status.path("health"), "status");
            String sync = Jsons.text(status.path("sync"), "status");
            Instant reconciled = ChangeSupport.parseTime(Jsons.text(status, "reconciledAt"));
            if (ChangeSupport.inWindow(reconciled, since, until) && (!health.isBlank() || !sync.isBlank())) {
                out.add(new ChangeRecord(appName + "-status", name(), serviceOr(service, appName), "argocd_health",
                        "Argo CD " + appName + " sync=" + (sync.isBlank() ? "unknown" : sync)
                                + " health=" + (health.isBlank() ? "unknown" : health),
                        reconciled, "argocd", appName));
            }
            for (JsonNode history : Jsons.array(status, "history")) {
                Instant at = ChangeSupport.parseTime(Jsons.text(history, "deployedAt"));
                if (!ChangeSupport.inWindow(at, since, until)) {
                    continue;
                }
                String revision = Jsons.text(history, "revision");
                out.add(new ChangeRecord(appName + "-" + Jsons.text(history, "id"), name(), serviceOr(service, appName),
                        "argocd_sync",
                        "Argo CD sync of " + appName + " revision " + (revision.isBlank() ? "unknown" : revision),
                        at, "argocd", revision));
            }
        }
        return out;
    }

    private Map<String, String> headers() {
        return Map.of("Authorization", "Bearer " + config.token, "Accept", "application/json");
    }

    private String base() {
        return ConnectorSupport.trimSlash(config.url);
    }

    private static String serviceOr(String service, String fallback) {
        return service == null || service.isBlank() ? fallback : service;
    }

    @Override
    public void probe() {
        http.get(base() + "/api/v1/applications?fields=items.metadata.name", headers());
    }
}
