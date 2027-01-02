package io.oncalllens.connector.opsgenie;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.TimelineEvent;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class OpsgenieConnector implements OpsConnector {
    private final AppConfig.Opsgenie config;
    private final JsonHttp http;

    public OpsgenieConnector(AppConfig.Opsgenie config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String id() { return "opsgenie"; }
    @Override public String displayName() { return "Opsgenie"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() {
        return EnumSet.of(Capability.ALERTS, Capability.INCIDENTS, Capability.WRITE_ACK, Capability.WRITE_NOTE);
    }

    private Map<String, String> headers() {
        return Map.of("Authorization", "GenieKey " + config.apiKey);
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        String url = ConnectorSupport.trimSlash(config.apiBase) + "/v2/alerts?query=" + JsonHttp.enc("status:open") + "&limit=100";
        List<Alert> alerts = new ArrayList<>();
        for (int page = 0; page < 120 && url != null && !url.isBlank(); page++) {
            JsonNode root = http.get(url, headers());
            for (JsonNode node : Jsons.array(root, "data")) {
                Alert alert = toAlert(node);
                if (Filters.alertMatches(alert, query)) {
                    alerts.add(alert);
                }
            }
            url = ConnectorSupport.absoluteUrl(config.apiBase, ConnectorSupport.nextLink(root));
        }
        return alerts;
    }

    @Override
    public Optional<Incident> getIncident(String id) {
        String base = ConnectorSupport.trimSlash(config.apiBase);
        JsonNode data;
        try {
            data = http.get(base + "/v2/alerts/" + JsonHttp.enc(id), headers()).path("data");
        } catch (io.oncalllens.http.ConnectorException e) {
            if (e.notFound()) {
                return Optional.empty();
            }
            throw e;
        }
        if (data.isMissingNode() || data.isEmpty()) {
            return Optional.empty();
        }
        List<String> notes = new ArrayList<>();
        List<TimelineEvent> timeline = new ArrayList<>();
        try {
            JsonNode logs = http.get(base + "/v2/alerts/" + JsonHttp.enc(id) + "/logs", headers());
            for (JsonNode log : Jsons.array(logs, "data")) {
                String text = Jsons.text(log, "log");
                notes.add(text);
                timeline.add(new TimelineEvent(
                        ConnectorSupport.parseInstant(Jsons.text(log, "createdAt")),
                        Jsons.text(log, "type", "log"),
                        text,
                        Jsons.text(log, "owner")));
            }
        } catch (RuntimeException ignored) {
        }
        return Optional.of(new Incident(
                Jsons.text(data, "id"),
                id(),
                Jsons.text(data, "message"),
                data.path("details").path("service").asString(Jsons.text(data, "source")),
                ConnectorSupport.severityFromUrgency(Jsons.text(data, "priority")),
                Jsons.text(data, "status"),
                ConnectorSupport.parseInstant(Jsons.text(data, "createdAt")),
                List.of(),
                notes,
                timeline,
                ""
        ));
    }

    @Override
    public void acknowledgeAlert(String alertId) {
        String url = ConnectorSupport.trimSlash(config.apiBase) + "/v2/alerts/" + JsonHttp.enc(alertId) + "/acknowledge";
        http.post(url, headers(), Map.of("note", "Acknowledged via oncall-lens"));
    }

    @Override
    public void addIncidentNote(String incidentId, String note) {
        String url = ConnectorSupport.trimSlash(config.apiBase) + "/v2/alerts/" + JsonHttp.enc(incidentId) + "/notes";
        http.post(url, headers(), Map.of("note", note));
    }

    private Alert toAlert(JsonNode node) {
        String service = node.path("details").path("service").asString(Jsons.text(node, "source"));
        return new Alert(
                Jsons.text(node, "id"),
                id(),
                Jsons.text(node, "message"),
                service,
                ConnectorSupport.severityFromUrgency(Jsons.text(node, "priority")),
                Jsons.text(node, "status"),
                ConnectorSupport.parseInstant(Jsons.text(node, "createdAt")),
                "",
                Map.of("tinyId", Jsons.text(node, "tinyId"))
        );
    }

    @Override
    public void probe() {
        http.get(ConnectorSupport.trimSlash(config.apiBase) + "/v2/alerts?limit=1", headers());
    }
}
