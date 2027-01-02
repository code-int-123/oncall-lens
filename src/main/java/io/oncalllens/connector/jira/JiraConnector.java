package io.oncalllens.connector.jira;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.connector.api.model.Ticket;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class JiraConnector implements OpsConnector {
    private final AppConfig.Jira config;
    private final JsonHttp http;

    public JiraConnector(AppConfig.Jira config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String id() { return "jira"; }
    @Override public String displayName() { return "Jira Service Management"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() {
        return EnumSet.of(Capability.TICKETS, Capability.WRITE_COMMENT);
    }

    private Map<String, String> headers() {
        if (AppConfig.notBlank(config.oauth.accessToken)) {
            return Map.of("Authorization", "Bearer " + config.oauth.accessToken);
        }
        return Map.of("Authorization", JsonHttp.basic(config.email, config.apiToken));
    }

    @Override
    public List<Ticket> searchTickets(Queries.TicketQuery query) {
        String jql = "order by updated DESC";
        if (query != null && query.query() != null && !query.query().isBlank()) {
            jql = "text ~ \"" + query.query().replace("\"", " ") + "\" order by updated DESC";
        } else if (query != null && query.service() != null && !query.service().isBlank()) {
            jql = "text ~ \"" + query.service().replace("\"", " ") + "\" order by updated DESC";
        }
        boolean v3 = true;
        List<Ticket> tickets = new ArrayList<>();
        int startAt = 0;
        for (int page = 0; page < 5; page++) {
            String url = v3
                    ? ConnectorSupport.trimSlash(config.baseUrl) + "/rest/api/3/search/jql?maxResults=50&startAt=" + startAt
                    + "&fields=summary,status,priority,updated,description,labels,*all&jql=" + JsonHttp.enc(jql)
                    : ConnectorSupport.trimSlash(config.baseUrl) + "/rest/api/2/search?maxResults=50&startAt=" + startAt
                    + "&jql=" + JsonHttp.enc(jql);
            JsonNode root;
            try {
                root = http.get(url, headers());
            } catch (RuntimeException e) {
                if (!v3 || page > 0) {
                    throw e;
                }
                v3 = false;
                page--;
                continue;
            }
            int count = 0;
            for (JsonNode issue : Jsons.array(root, "issues")) {
                count++;
                JsonNode fields = issue.path("fields");
                Ticket ticket = new Ticket(
                        Jsons.text(issue, "key"),
                        id(),
                        ticketTitle(fields),
                        fields.path("status").path("name").asString(""),
                        firstLabel(fields),
                        fields.path("priority").path("name").asString(""),
                        ConnectorSupport.parseInstant(fields.path("updated").asString("")),
                        ConnectorSupport.trimSlash(config.baseUrl) + "/browse/" + Jsons.text(issue, "key"),
                        flattenDescription(fields.path("description"))
                );
                if (Filters.ticketMatches(ticket, query)) {
                    tickets.add(ticket);
                }
            }
            int total = root.path("total").asInt(startAt + count);
            startAt += count;
            if (count == 0 || startAt >= total) {
                break;
            }
        }
        return tickets;
    }

    @Override
    public void commentOnTicket(String ticketId, String comment) {
        String base = ConnectorSupport.trimSlash(config.baseUrl) + "/rest/api/3/issue/" + JsonHttp.enc(ticketId) + "/comment";
        try {
            http.post(base, headers(), Map.of("body", adf(comment)));
        } catch (RuntimeException first) {
            String fallback = ConnectorSupport.trimSlash(config.baseUrl) + "/rest/api/2/issue/" + JsonHttp.enc(ticketId) + "/comment";
            http.post(fallback, headers(), Map.of("body", comment));
        }
    }

    @Override
    public void publishReport(String target, String title, String body) {
        commentOnTicket(target, title + "\n\n" + body);
    }

    public static String ticketTitle(JsonNode fields) {
        String summary = fields == null ? "" : fields.path("summary").asString("");
        if (!summary.isBlank()) {
            return summary;
        }
        if (fields != null && fields.isObject()) {
            var names = fields.propertyNames();
            if (names != null) {
                for (String name : names) {
                    if (name != null && name.startsWith("customfield_")) {
                        String value = fields.path(name).asString("");
                        if (!value.isBlank() && !value.startsWith("{") && !value.startsWith("[")) {
                            return value;
                        }
                    }
                }
            }
        }
        return summary;
    }

    private static String firstLabel(JsonNode fields) {
        for (JsonNode label : Jsons.array(fields, "labels")) {
            return label.asString("");
        }
        return "";
    }

    public static Map<String, Object> adf(String comment) {
        return Map.of(
                "type", "doc",
                "version", 1,
                "content", List.of(Map.of(
                        "type", "paragraph",
                        "content", List.of(Map.of("type", "text", "text", comment == null ? "" : comment)))));
    }

    private static String flattenDescription(JsonNode description) {
        if (description == null || description.isMissingNode() || description.isNull()) {
            return "";
        }
        if (description.isString()) {
            return description.asString("");
        }
        return description.toString();
    }

    @Override
    public void probe() {
        // Search answers anonymous callers with an empty list, so ask who the caller is instead.
        http.get(ConnectorSupport.trimSlash(config.baseUrl) + "/rest/api/2/myself", headers());
    }
}
