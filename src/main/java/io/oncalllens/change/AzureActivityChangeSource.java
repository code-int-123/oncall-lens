package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AzureActivityChangeSource implements ChangeSource {
    private final AppConfig.AzureActivity config;
    private final JsonHttp http;

    public AzureActivityChangeSource(AppConfig.AzureActivity config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String name() { return "azure-activity"; }
    @Override public String type() { return "azure-activity"; }
    @Override public boolean enabled() {
        return AppConfig.notBlank(config.subscriptionId) && AppConfig.notBlank(config.accessToken);
    }

    @Override
    public List<ChangeRecord> changes(String service, Instant since, Instant until) {
        Instant start = since == null ? Instant.now().minusSeconds(6 * 3600) : since;
        Instant end = until == null ? Instant.now() : until;
        String filter = "eventTimestamp ge '" + start + "' and eventTimestamp le '" + end + "'";
        String azureBase = AppConfig.notBlank(config.endpoint) ? config.endpoint : "https://management.azure.com";
        String url = azureBase.replaceAll("/$", "") + "/subscriptions/" + JsonHttp.enc(config.subscriptionId)
                + "/providers/Microsoft.Insights/eventtypes/management/values?api-version=2015-04-01&$filter="
                + JsonHttp.enc(filter);
        JsonNode root = http.get(url, Map.of("Authorization", "Bearer " + config.accessToken, "Accept", "application/json"));
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode event : Jsons.array(root, "value")) {
            Instant at = ChangeSupport.parseTime(Jsons.text(event, "eventTimestamp"));
            String resourceId = Jsons.text(event, "resourceId");
            String operation = event.path("operationName").path("localizedValue").asString(
                    event.path("operationName").path("value").asString(""));
            String status = event.path("status").path("value").asString("");
            if (!ChangeSupport.inWindow(at, since, until)
                    || !ChangeSupport.matches(service, resourceId, operation, Jsons.text(event, "resourceGroupName"))) {
                continue;
            }
            out.add(new ChangeRecord(Jsons.text(event, "eventDataId", Jsons.text(event, "correlationId")), name(),
                    service == null || service.isBlank() ? resourceId : service, "azure_activity",
                    "Azure " + operation + (status.isBlank() ? "" : " (" + status + ")")
                            + (resourceId.isBlank() ? "" : " on " + resourceId),
                    at, Jsons.text(event, "caller"), resourceId));
        }
        return out;
    }

    @Override
    public void probe() {
        changes("", Instant.now().minusSeconds(300), Instant.now());
    }
}
