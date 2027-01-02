package io.oncalllens.connector.pagerduty;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.http.ConnectorException;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.security.OAuthRefreshService;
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

public final class PagerDutyConnector implements OpsConnector {
    private final AppConfig.PagerDuty config;
    private final JsonHttp http;
    private final OAuthRefreshService oauth;

    public PagerDutyConnector(AppConfig.PagerDuty config, JsonHttp http) {
        this(config, http, null);
    }

    public PagerDutyConnector(AppConfig.PagerDuty config, JsonHttp http, OAuthRefreshService oauth) {
        this.config = config;
        this.http = http;
        this.oauth = oauth;
    }

    @Override public String id() { return "pagerduty"; }
    @Override public String displayName() { return "PagerDuty"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() {
        return EnumSet.of(Capability.ALERTS, Capability.INCIDENTS, Capability.WRITE_ACK, Capability.WRITE_NOTE);
    }

    private JsonNode get(String url) {
        try {
            return http.get(url, headers());
        } catch (ConnectorException e) {
            if (e.status() == 401 && refreshExpiredToken()) {
                return http.get(url, headers());
            }
            throw e;
        }
    }

    private boolean refreshExpiredToken() {
        if (oauth == null || config.oauth == null || !config.oauth.enabled()) {
            return false;
        }
        try {
            oauth.refresh("pagerduty", config.oauth,
                    AppConfig.notBlank(config.oauth.tokenUrl) ? config.oauth.tokenUrl
                            : "https://identity.pagerduty.com/oauth/token",
                    true);
            return AppConfig.notBlank(config.oauth.accessToken);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private Map<String, String> headers() {
        if (config.oauth != null && config.oauth.accessToken != null && !config.oauth.accessToken.isBlank()) {
            return Map.of(
                    "Authorization", "Bearer " + config.oauth.accessToken,
                    "Accept", "application/vnd.pagerduty+json;version=2"
            );
        }
        return ConnectorSupport.pagerDutyHeaders(config.apiToken);
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        List<Alert> alerts = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        int offset = 0;
        for (int page = 0; page < 120; page++) {
            String url = ConnectorSupport.trimSlash(config.apiBase)
                    + "/incidents?statuses[]=triggered&statuses[]=acknowledged&statuses[]=reopened&limit=100&offset=" + offset;
            JsonNode root = get(url);
            int count = 0;
            int fresh = 0;
            for (JsonNode node : Jsons.array(root, "incidents")) {
                count++;
                Alert alert = toAlert(node);
                if (alert.id() != null && !seen.add(alert.id())) {
                    continue;
                }
                fresh++;
                if (Filters.alertMatches(alert, query)) {
                    alerts.add(alert);
                }
            }
            if (!root.path("more").asBoolean(false) || count == 0 || fresh == 0) {
                break;
            }
            offset += count;
        }
        return alerts;
    }

    @Override
    public Optional<Incident> getIncident(String id) {
        String base = ConnectorSupport.trimSlash(config.apiBase);
        JsonNode incident;
        try {
            incident = get(base + "/incidents/" + JsonHttp.enc(id)).path("incident");
        } catch (io.oncalllens.http.ConnectorException e) {
            if (e.notFound()) {
                return Optional.empty();
            }
            throw e;
        }
        if (incident.isMissingNode() || incident.isEmpty()) {
            return Optional.empty();
        }
        List<String> notes = new ArrayList<>();
        try {
            JsonNode notesRoot = get(base + "/incidents/" + JsonHttp.enc(id) + "/notes");
            for (JsonNode note : Jsons.array(notesRoot, "notes")) {
                notes.add(Jsons.text(note, "content"));
            }
        } catch (RuntimeException ignored) {
            // notes are optional
        }
        List<TimelineEvent> timeline = new ArrayList<>();
        try {
            JsonNode logs = get(base + "/incidents/" + JsonHttp.enc(id) + "/log_entries");
            for (JsonNode entry : Jsons.array(logs, "log_entries")) {
                timeline.add(new TimelineEvent(
                        ConnectorSupport.parseInstant(Jsons.text(entry, "created_at")),
                        Jsons.text(entry, "type", "event"),
                        Jsons.text(entry, "summary", Jsons.text(entry, "type")),
                        entry.path("agent").path("summary").asString("")));
            }
        } catch (RuntimeException ignored) {
            // timeline is optional
        }
        List<String> responders = new ArrayList<>();
        for (JsonNode assignment : Jsons.array(incident, "assignments")) {
            responders.add(assignment.path("assignee").path("summary").asString(""));
        }
        JsonNode service = incident.path("service");
        return Optional.of(new Incident(
                Jsons.text(incident, "id"),
                id(),
                Jsons.text(incident, "title"),
                service.path("summary").asString(""),
                ConnectorSupport.severityFromUrgency(Jsons.text(incident, "urgency")),
                Jsons.text(incident, "status"),
                ConnectorSupport.parseInstant(Jsons.text(incident, "created_at")),
                responders,
                notes,
                timeline,
                Jsons.text(incident, "html_url")
        ));
    }

    @Override
    public void acknowledgeAlert(String alertId) {
        String url = ConnectorSupport.trimSlash(config.apiBase) + "/incidents/" + JsonHttp.enc(alertId);
        http.put(url, headers(),
                Map.of("incident", Map.of("type", "incident_reference", "status", "acknowledged")));
    }

    @Override
    public void addIncidentNote(String incidentId, String note) {
        String url = ConnectorSupport.trimSlash(config.apiBase) + "/incidents/" + JsonHttp.enc(incidentId) + "/notes";
        http.post(url, headers(), Map.of("note", Map.of("content", note)));
    }

    private Alert toAlert(JsonNode node) {
        JsonNode service = node.path("service");
        return new Alert(
                Jsons.text(node, "id"),
                id(),
                Jsons.text(node, "title"),
                service.path("summary").asString(""),
                ConnectorSupport.severityFromUrgency(Jsons.text(node, "urgency")),
                Jsons.text(node, "status"),
                ConnectorSupport.parseInstant(Jsons.text(node, "created_at")),
                Jsons.text(node, "html_url"),
                Map.of("incident_number", Jsons.text(node, "incident_number"))
        );
    }

    @Override
    public void probe() {
        get(ConnectorSupport.trimSlash(config.apiBase) + "/incidents?limit=1");
    }
}
