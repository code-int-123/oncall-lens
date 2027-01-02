package io.oncalllens.webhook;

import io.oncalllens.change.ChangeSupport;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class WebhookParser {
    private WebhookParser() {}

    public static List<WebhookEvent> parse(String source, String body) {
        JsonNode root = Jsons.parse(body);
        List<WebhookEvent> events = new ArrayList<>();
        if (root.has("deliveries") && root.get("deliveries").isArray()) {
            for (JsonNode item : root.get("deliveries")) {
                events.add(fixture(source, item, body));
            }
            return events;
        }
        if (root.has("deliveryId") || root.has("incidentId")) {
            events.add(fixture(source, root, body));
            return events;
        }
        String src = source == null ? "" : source.toLowerCase(Locale.ROOT);
        switch (src) {
            case "pagerduty" -> events.add(pagerduty(root, body));
            case "opsgenie" -> events.add(opsgenie(root, body));
            case "alertmanager" -> events.addAll(alertmanager(root, body, "alertmanager"));
            case "grafana" -> events.addAll(alertmanager(root, body, "grafana"));
            case "datadog" -> events.add(datadog(root, body));
            default -> events.add(fixture(source, root, body));
        }
        return events;
    }

    private static WebhookEvent fixture(String source, JsonNode node, String raw) {
        String incident = first(Jsons.text(node, "incidentId"), Jsons.text(node, "id"), "unknown");
        String delivery = first(Jsons.text(node, "deliveryId"), incident + "-" + Jsons.text(node, "status"));
        Instant at = ConnectorSupport.parseInstant(Jsons.text(node, "occurredAt"));
        return new WebhookEvent(source, delivery, incident, Jsons.text(node, "service"),
                first(Jsons.text(node, "title"), incident), first(Jsons.text(node, "status"), "triggered"),
                at == null ? Instant.now() : at, raw);
    }

    private static WebhookEvent pagerduty(JsonNode root, String raw) {
        JsonNode event = root.has("event") ? root.get("event") : root;
        JsonNode data = event.has("data") ? event.get("data") : event;
        String type = first(Jsons.text(event, "event_type"), Jsons.text(data, "status"), "triggered");
        String status = type.contains(".") ? type.substring(type.indexOf('.') + 1) : type;
        Instant at = ConnectorSupport.parseInstant(first(Jsons.text(event, "occurred_at"), Jsons.text(data, "created_at")));
        String service = Jsons.text(data.path("service"), "summary", Jsons.text(data.path("service"), "name"));
        return new WebhookEvent("pagerduty", first(Jsons.text(event, "id"), Jsons.text(data, "id")),
                first(Jsons.text(data, "id"), Jsons.text(data, "incident_number")),
                service, first(Jsons.text(data, "title"), Jsons.text(data, "summary")),
                status, at == null ? Instant.now() : at, raw);
    }

    private static WebhookEvent opsgenie(JsonNode root, String raw) {
        JsonNode alert = root.has("alert") ? root.get("alert") : root;
        String action = first(Jsons.text(root, "action"), Jsons.text(alert, "status"), "Create");
        String updated = Jsons.text(alert, "updatedAt");
        String created = first(Jsons.text(alert, "createdAt"), Jsons.text(root, "occurredAt"));
        // createdAt never changes, so later actions are timed by updatedAt (epoch nanoseconds).
        Instant at = ChangeSupport.parseTime("create".equalsIgnoreCase(action) ? created : first(updated, created));
        String id = first(Jsons.text(alert, "alertId"), Jsons.text(alert, "tinyId"));
        // Every action on an alert carries the same alert id, so the id alone would drop the Close.
        String delivery = id + "-" + action + (updated.isBlank() ? "" : "-" + updated);
        return new WebhookEvent("opsgenie", delivery, id,
                Jsons.text(alert, "source"), first(Jsons.text(alert, "message"), Jsons.text(alert, "alias")),
                action, at == null ? Instant.now() : at, raw);
    }

    private static List<WebhookEvent> alertmanager(JsonNode root, String raw, String source) {
        List<WebhookEvent> events = new ArrayList<>();
        List<JsonNode> alerts = Jsons.array(root, "alerts");
        if (alerts.isEmpty()) {
            alerts = List.of(root);
        }
        for (JsonNode alert : alerts) {
            JsonNode labels = alert.path("labels");
            String fingerprint = first(Jsons.text(alert, "fingerprint"), Jsons.text(labels, "alertname"), "alert");
            String status = first(Jsons.text(alert, "status"), Jsons.text(root, "status"), "firing");
            String startsAt = first(Jsons.text(alert, "startsAt"), Jsons.text(root, "startsAt"));
            Instant at = ConnectorSupport.parseInstant(startsAt);
            if ("resolved".equalsIgnoreCase(status)) {
                Instant ended = ConnectorSupport.parseInstant(Jsons.text(alert, "endsAt"));
                if (ended != null && (at == null || ended.isAfter(at))) {
                    at = ended;
                }
            }
            // startsAt is stable across repeat notifications and changes when the alert fires again.
            String delivery = fingerprint + "-" + status + (startsAt.isBlank() ? "" : "-" + startsAt);
            String service = first(Jsons.text(labels, "service"), Jsons.text(labels, "job"), Jsons.text(labels, "app"));
            events.add(new WebhookEvent(source, delivery, fingerprint, service,
                    first(Jsons.text(labels, "alertname"), Jsons.text(alert.path("annotations"), "summary")),
                    status, at == null ? Instant.now() : at, raw));
        }
        return events;
    }

    private static WebhookEvent datadog(JsonNode root, String raw) {
        // "id" is the event id and differs between the trigger and the recovery of one monitor.
        String id = first(Jsons.text(root, "alert_id"), Jsons.text(root, "aggreg_key"), Jsons.text(root, "id"));
        String transition = first(Jsons.text(root, "alert_transition"), Jsons.text(root, "alert_type"), "Triggered");
        Instant at = ConnectorSupport.parseInstant(first(Jsons.text(root, "date"), Jsons.text(root, "last_updated")));
        return new WebhookEvent("datadog", first(Jsons.text(root, "id"), id) + "-" + transition, id,
                first(Jsons.text(root, "service"), tag(Jsons.text(root, "tags"), "service")),
                first(Jsons.text(root, "title"), Jsons.text(root, "event_title")),
                transition, at == null ? Instant.now() : at, raw);
    }

    private static String tag(String tags, String key) {
        if (tags == null) {
            return "";
        }
        for (String part : tags.split(",")) {
            String[] kv = part.split(":", 2);
            if (kv.length == 2 && kv[0].trim().equals(key)) {
                return kv[1].trim();
            }
        }
        return "";
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
