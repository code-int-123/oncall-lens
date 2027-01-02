package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.kb.AwsSigV4;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CloudTrailChangeSource implements ChangeSource {
    private final AppConfig.CloudTrail config;
    private final JsonHttp http;

    public CloudTrailChangeSource(AppConfig.CloudTrail config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String name() { return "cloudtrail"; }
    @Override public String type() { return "cloudtrail"; }
    @Override public boolean enabled() {
        return AppConfig.notBlank(config.accessKey) && AppConfig.notBlank(config.secretKey);
    }

    @Override
    public List<ChangeRecord> changes(String service, Instant since, Instant until) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (since != null) {
            body.put("StartTime", since.getEpochSecond());
        }
        if (until != null) {
            body.put("EndTime", until.getEpochSecond());
        }
        body.put("MaxResults", 50);
        if (service != null && !service.isBlank()) {
            body.put("LookupAttributes", List.of(Map.of("AttributeKey", "ResourceName", "AttributeValue", service)));
        }
        String payload = Jsons.stringify(body);
        String region = AppConfig.notBlank(config.region) ? config.region : "us-east-1";
        String url = AppConfig.notBlank(config.endpoint) ? config.endpoint
                : "https://cloudtrail." + region + ".amazonaws.com/";
        Map<String, String> headers = AwsSigV4.sign("POST", URI.create(url),
                Map.of("content-type", "application/x-amz-json-1.1",
                        "accept", "application/json",
                        "x-amz-target", "com.amazonaws.cloudtrail.v20131101.CloudTrail_20131101.LookupEvents"),
                payload, config.accessKey, config.secretKey, config.sessionToken, region, "cloudtrail", Instant.now());
        JsonNode root = http.exchange("POST", url, headers, payload);
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode event : Jsons.array(root, "Events")) {
            Instant at = ChangeSupport.parseTime(event.get("EventTime") == null ? Jsons.text(event, "EventTime")
                    : event.get("EventTime").isNumber() ? event.get("EventTime").asDouble() : Jsons.text(event, "EventTime"));
            if (!ChangeSupport.inWindow(at, since, until)) {
                continue;
            }
            String resource = resourceName(event);
            String eventName = Jsons.text(event, "EventName");
            if (!ChangeSupport.matches(service, resource, eventName, Jsons.text(event, "Username"), event.toString())) {
                continue;
            }
            out.add(new ChangeRecord(Jsons.text(event, "EventId"), name(),
                    service == null || service.isBlank() ? resource : service, "cloudtrail",
                    "CloudTrail " + eventName + (resource.isBlank() ? "" : " on " + resource),
                    at, Jsons.text(event, "Username"), Jsons.text(event, "EventId")));
        }
        return out;
    }

    private static String resourceName(JsonNode event) {
        for (JsonNode resource : Jsons.array(event, "Resources")) {
            String name = Jsons.text(resource, "ResourceName");
            if (!name.isBlank()) {
                return name;
            }
        }
        return "";
    }

    @Override
    public void probe() {
        changes("", Instant.now().minusSeconds(300), Instant.now());
    }
}
