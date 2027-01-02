package io.oncalllens.connector.servicenow;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.CmdbCi;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.api.model.TimelineEvent;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class ServiceNowConnector implements OpsConnector {
    private final AppConfig.ServiceNow config;
    private final JsonHttp http;

    public ServiceNowConnector(AppConfig.ServiceNow config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String id() { return "servicenow"; }
    @Override public String displayName() { return "ServiceNow"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() {
        return EnumSet.of(Capability.ALERTS, Capability.INCIDENTS, Capability.TICKETS, Capability.CHANGES,
                Capability.CMDB, Capability.WRITE_NOTE);
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        List<Alert> alerts = new ArrayList<>();
        for (JsonNode row : table("incident", "active=true^ORDERBYDESCopened_at", 50,
                "sys_id,number,short_description,priority,state,opened_at,cmdb_ci")) {
            Alert alert = toAlert(row);
            if (Filters.alertMatches(alert, query)) {
                alerts.add(alert);
            }
        }
        return alerts;
    }

    @Override
    public Optional<Incident> getIncident(String id) {
        JsonNode row = findIncident(id);
        if (row == null || row.isMissingNode() || row.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(toIncident(row));
    }

    private Incident toIncident(JsonNode row) {
        List<String> notes = new ArrayList<>();
        addNote(notes, field(row, "work_notes"));
        addNote(notes, field(row, "comments"));
        addNote(notes, field(row, "close_notes"));
        List<String> responders = new ArrayList<>();
        String assignee = field(row, "assigned_to");
        if (!assignee.isBlank()) {
            responders.add(assignee);
        }
        List<TimelineEvent> timeline = new ArrayList<>();
        Instant opened = ConnectorSupport.parseInstant(field(row, "opened_at"));
        Instant updated = ConnectorSupport.parseInstant(field(row, "sys_updated_on"));
        if (opened != null) {
            timeline.add(new TimelineEvent(opened, "opened", field(row, "short_description"), field(row, "caller_id")));
        }
        if (updated != null) {
            timeline.add(new TimelineEvent(updated, "updated", "Last ServiceNow update", assignee));
        }
        String number = field(row, "number");
        return new Incident(
                number.isBlank() ? field(row, "sys_id") : number,
                id(),
                incidentTitle(row),
                field(row, "cmdb_ci"),
                severity(field(row, "priority")),
                field(row, "state"),
                opened,
                responders,
                notes,
                timeline,
                incidentUrl(field(row, "sys_id"))
        );
    }

    @Override
    public List<Incident> listIncidents(Queries.AlertQuery query) {
        List<Incident> incidents = new ArrayList<>();
        for (JsonNode row : table("incident", "active=true^ORDERBYDESCopened_at", 50,
                "sys_id,number,short_description,priority,state,opened_at,cmdb_ci,assigned_to,work_notes,comments,caller_id,sys_updated_on")) {
            Incident incident = toIncident(row);
            if (query == null || Filters.serviceMatches(incident.service(), query.service())
                    || Filters.serviceMatches(incident.title(), query.service())) {
                incidents.add(incident);
            }
        }
        return incidents;
    }

    @Override
    public List<Ticket> searchTickets(Queries.TicketQuery query) {
        String encoded = "ORDERBYDESCsys_updated_on";
        if (query != null && query.query() != null && !query.query().isBlank()) {
            encoded = "short_descriptionLIKE" + sanitize(query.query()) + "^OR" + encoded;
        } else if (query != null && query.service() != null && !query.service().isBlank()) {
            encoded = "short_descriptionLIKE" + sanitize(query.service()) + "^OR" + encoded;
        }
        List<Ticket> tickets = new ArrayList<>();
        for (JsonNode row : table("incident", encoded, 50,
                "sys_id,number,short_description,state,priority,sys_updated_on,cmdb_ci,description")) {
            Ticket ticket = new Ticket(
                    field(row, "number").isBlank() ? field(row, "sys_id") : field(row, "number"),
                    id(),
                    incidentTitle(row),
                    field(row, "state"),
                    field(row, "cmdb_ci"),
                    field(row, "priority"),
                    ConnectorSupport.parseInstant(field(row, "sys_updated_on")),
                    incidentUrl(field(row, "sys_id")),
                    field(row, "description")
            );
            if (Filters.ticketMatches(ticket, query)) {
                tickets.add(ticket);
            }
        }
        return tickets;
    }

    @Override
    public List<ChangeEvent> recentChanges(Queries.ChangeQuery query) {
        List<ChangeEvent> changes = new ArrayList<>();
        for (JsonNode row : table("change_request", "ORDERBYDESCsys_updated_on", 50,
                "sys_id,number,short_description,type,start_date,sys_updated_on,cmdb_ci,requested_by")) {
            Instant at = ConnectorSupport.parseInstant(firstNonBlank(field(row, "start_date"), field(row, "sys_updated_on")));
            String service = field(row, "cmdb_ci");
            if (query != null && !Filters.serviceMatches(service, query.service())
                    && !Filters.serviceMatches(field(row, "short_description"), query.service())) {
                continue;
            }
            if (query != null && !Filters.inWindow(at, query.since(), query.until())) {
                continue;
            }
            changes.add(new ChangeEvent(
                    field(row, "number").isBlank() ? field(row, "sys_id") : field(row, "number"),
                    id(),
                    service,
                    field(row, "type").isBlank() ? "change" : field(row, "type"),
                    incidentTitle(row),
                    at,
                    field(row, "requested_by")
            ));
        }
        return changes;
    }

    @Override
    public List<CmdbCi> lookupCmdb(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        String encoded = looksLikeSysId(query)
                ? "sys_id=" + sanitize(query)
                : "nameLIKE" + sanitize(query) + "^ORsys_id=" + sanitize(query);
        List<CmdbCi> items = new ArrayList<>();
        for (JsonNode row : table("cmdb_ci", encoded, 20,
                "sys_id,name,sys_class_name,operational_status,short_description,ip_address,fqdn")) {
            items.add(new CmdbCi(
                    field(row, "sys_id"),
                    field(row, "name"),
                    field(row, "sys_class_name"),
                    field(row, "operational_status"),
                    incidentTitle(row),
                    field(row, "ip_address"),
                    field(row, "fqdn"),
                    id()
            ));
        }
        return items;
    }

    @Override
    public void publishReport(String target, String title, String body) {
        addIncidentNote(target, title + "\n\n" + body);
    }

    @Override
    public void addIncidentNote(String incidentId, String note) {
        JsonNode row = findIncident(incidentId);
        if (row == null) {
            throw new IllegalArgumentException("ServiceNow incident not found: " + incidentId);
        }
        String sysId = field(row, "sys_id");
        String url = apiBase() + "/api/now/table/incident/" + JsonHttp.enc(sysId);
        http.patch(url, headers(), Map.of("work_notes", note == null ? "" : note));
    }

    private JsonNode findIncident(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        if (looksLikeSysId(id)) {
            JsonNode root = http.get(apiBase() + "/api/now/table/incident/" + JsonHttp.enc(id)
                    + "?sysparm_display_value=all", headers());
            JsonNode result = root.path("result");
            return result.isMissingNode() || result.isEmpty() ? null : result;
        }
        List<JsonNode> rows = table("incident", "number=" + sanitize(id), 1,
                "sys_id,number,short_description,priority,state,opened_at,sys_updated_on,cmdb_ci,assigned_to,caller_id,work_notes,comments,close_notes,description");
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private List<JsonNode> table(String table, String query, int limit, String fields) {
        List<JsonNode> rows = new ArrayList<>();
        int offset = 0;
        for (int page = 0; page < 5; page++) {
            String url = apiBase() + "/api/now/table/" + table
                    + "?sysparm_display_value=all&sysparm_limit=" + limit
                    + "&sysparm_offset=" + offset
                    + "&sysparm_fields=" + JsonHttp.enc(fields)
                    + "&sysparm_query=" + JsonHttp.enc(query);
            JsonNode root = http.get(url, headers());
            List<JsonNode> batch = Jsons.array(root, "result");
            rows.addAll(batch);
            if (batch.size() < limit) {
                break;
            }
            offset += batch.size();
        }
        return rows;
    }

    private Alert toAlert(JsonNode row) {
        String number = field(row, "number");
        return new Alert(
                number.isBlank() ? field(row, "sys_id") : number,
                id(),
                incidentTitle(row),
                field(row, "cmdb_ci"),
                severity(field(row, "priority")),
                field(row, "state"),
                ConnectorSupport.parseInstant(field(row, "opened_at")),
                incidentUrl(field(row, "sys_id")),
                Map.of("sys_id", field(row, "sys_id"))
        );
    }

    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        if (AppConfig.notBlank(config.token)) {
            headers.put("Authorization", "Bearer " + config.token);
        } else {
            headers.put("Authorization", JsonHttp.basic(config.user, config.password));
        }
        return headers;
    }

    private String apiBase() {
        return ConnectorSupport.trimSlash(config.resolvedUrl());
    }

    private String incidentUrl(String sysId) {
        if (sysId == null || sysId.isBlank()) {
            return apiBase();
        }
        return apiBase() + "/nav_to.do?uri=incident.do?sys_id=" + sysId;
    }

    public static String incidentTitle(JsonNode row) {
        String title = field(row, "short_description");
        if (!title.isBlank()) {
            return title;
        }
        title = field(row, "u_short_description");
        if (!title.isBlank()) {
            return title;
        }
        return field(row, "description");
    }

    static String field(JsonNode row, String name) {
        if (row == null) {
            return "";
        }
        JsonNode node = row.get(name);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return "";
        }
        if (node.isObject()) {
            String display = Jsons.text(node, "display_value");
            return display.isBlank() ? Jsons.text(node, "value") : display;
        }
        return node.asString("");
    }

    static String severity(String priority) {
        if (priority == null) {
            return "unknown";
        }
        String value = priority.toLowerCase(Locale.ROOT);
        if (value.startsWith("1") || value.contains("critical")) {
            return "critical";
        }
        if (value.startsWith("2") || value.contains("high")) {
            return "critical";
        }
        if (value.startsWith("3") || value.contains("moderate") || value.contains("medium")) {
            return "warning";
        }
        return "info";
    }

    static boolean looksLikeSysId(String id) {
        return id != null && id.matches("(?i)[0-9a-f]{32}");
    }

    private static String sanitize(String value) {
        return value.replace("^", " ").replace("=", " ").trim();
    }

    private static void addNote(List<String> notes, String value) {
        if (value != null && !value.isBlank()) {
            notes.add(value);
        }
    }

    private static String firstNonBlank(String a, String b) {
        return a != null && !a.isBlank() ? a : b;
    }

    @Override
    public void probe() {
        http.get(apiBase() + "/api/now/table/incident?sysparm_limit=1&sysparm_fields=sys_id", headers());
    }
}
