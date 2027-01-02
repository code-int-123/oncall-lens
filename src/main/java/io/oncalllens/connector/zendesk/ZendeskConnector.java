package io.oncalllens.connector.zendesk;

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

public final class ZendeskConnector implements OpsConnector {
    private final AppConfig.Zendesk config;
    private final JsonHttp http;

    public ZendeskConnector(AppConfig.Zendesk config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String id() { return "zendesk"; }
    @Override public String displayName() { return "Zendesk"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() {
        return EnumSet.of(Capability.TICKETS, Capability.WRITE_COMMENT);
    }

    private Map<String, String> headers() {
        if (AppConfig.notBlank(config.oauth.accessToken)) {
            return Map.of("Authorization", "Bearer " + config.oauth.accessToken);
        }
        return Map.of("Authorization", JsonHttp.basic(config.email + "/token", config.apiToken));
    }

    @Override
    public List<Ticket> searchTickets(Queries.TicketQuery query) {
        String q = "type:ticket";
        if (query != null && query.query() != null && !query.query().isBlank()) {
            q += " " + query.query();
        } else if (query != null && query.service() != null && !query.service().isBlank()) {
            q += " " + query.service();
        }
        String url = config.apiBase() + "/api/v2/search.json?query=" + JsonHttp.enc(q);
        List<Ticket> tickets = new ArrayList<>();
        for (int page = 0; page < 5 && url != null && !url.isBlank(); page++) {
            JsonNode root = http.get(url, headers());
            for (JsonNode node : Jsons.array(root, "results")) {
                Ticket ticket = new Ticket(
                        String.valueOf(node.path("id").asLong()),
                        id(),
                        Jsons.text(node, "subject", Jsons.text(node, "raw_subject")),
                        Jsons.text(node, "status"),
                        "",
                        Jsons.text(node, "priority"),
                        ConnectorSupport.parseInstant(Jsons.text(node, "updated_at")),
                        Jsons.text(node, "url").replace("/api/v2/tickets/", "/agent/tickets/").replace(".json", ""),
                        Jsons.text(node, "description")
                );
                if (Filters.ticketMatches(ticket, query)) {
                    tickets.add(ticket);
                }
            }
            url = ConnectorSupport.absoluteUrl(config.apiBase(), ConnectorSupport.nextLink(root));
        }
        return tickets;
    }

    @Override
    public void commentOnTicket(String ticketId, String comment) {
        String url = config.apiBase() + "/api/v2/tickets/" + JsonHttp.enc(ticketId) + ".json";
        http.put(url, headers(), Map.of("ticket", Map.of("comment", Map.of("body", comment, "public", false))));
    }

    @Override
    public void probe() {
        http.get(config.apiBase() + "/api/v2/search.json?per_page=1&query=" + JsonHttp.enc("type:ticket"), headers());
    }
}
