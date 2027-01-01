package io.oncalllens.connector;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.pagerduty.PagerDutyConnector;
import io.oncalllens.connector.zendesk.ZendeskConnector;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectorBranchPushTest {
    @Test
    void zendeskUsesOauthBearerAndPagesUntilTheLastLink() {
        FixtureTransport transport = new FixtureTransport()
                .onBody("GET", "page=2", """
                        {"results":[{"id":12,"subject":"checkout retry","status":"open","priority":"normal",
                          "updated_at":"2026-12-01T00:01:00Z","url":"https://lumencart.zendesk.test/api/v2/tickets/12.json",
                          "description":"retry"}],
                         "next_page":null}
                        """)
                .onBody("GET", "query=", """
                        {"results":[{"id":11,"subject":"checkout spinner","status":"open","priority":"high",
                          "updated_at":"2026-12-01T00:00:00Z","url":"https://lumencart.zendesk.test/api/v2/tickets/11.json",
                          "description":"pay failed"}],
                         "next_page":"https://lumencart.zendesk.test/api/v2/search.json?page=2"}
                        """)
                .onBody("PUT", "/tickets/11.json", "{\"ticket\":{\"id\":11}}");
        AppConfig.Zendesk config = new AppConfig.Zendesk();
        config.subdomain = "lumencart";
        config.email = "alex@lumencart.test";
        config.apiToken = "token";
        config.apiBase = "https://lumencart.zendesk.test";
        config.oauth.accessToken = "zd-oauth";
        ZendeskConnector connector = new ZendeskConnector(config, new JsonHttp(transport, new SecretRedactor()));
        assertTrue(connector.enabled());
        assertEquals("Zendesk", connector.displayName());
        assertFalse(connector.capabilities().isEmpty());
        var tickets = connector.searchTickets(new Queries.TicketQuery(null, "checkout", null, null, 20));
        assertEquals(2, tickets.size());
        assertEquals("11", tickets.getFirst().id());
        connector.commentOnTicket("11", "looking");
        assertTrue(transport.lastHeaders().get("Authorization").startsWith("Bearer "));
    }

    @Test
    void pagerDutyOauthHeaderAndMissingIncidentNotesStayEmpty() {
        FixtureTransport transport = new FixtureTransport()
                .onBody("GET", "/incidents/PINC1", "{\"incident\":{\"id\":\"PINC1\",\"title\":\"latency\",\"status\":\"triggered\",\"created_at\":\"2026-12-01T00:00:00Z\",\"service\":{\"summary\":\"checkout-api\"}}}")
                .onStatus("GET", "/incidents/PINC1/notes", 500, "notes down")
                .onStatus("GET", "/incidents/PINC1/log_entries", 500, "logs down")
                .onStatus("GET", "/incidents/missing", 404, "gone");
        AppConfig.PagerDuty config = new AppConfig.PagerDuty();
        config.apiToken = "pd";
        config.apiBase = "https://pagerduty.example.test";
        config.oauth.accessToken = "pd-oauth";
        PagerDutyConnector connector = new PagerDutyConnector(config, new JsonHttp(transport, new SecretRedactor()));
        assertTrue(connector.enabled());
        assertEquals("PagerDuty", connector.displayName());
        var incident = connector.getIncident("PINC1").orElseThrow();
        assertEquals("PINC1", incident.id());
        assertTrue(incident.notes().isEmpty());
        assertTrue(transport.lastHeaders().get("Authorization").contains("pd-oauth"));
        assertTrue(connector.getIncident("missing").isEmpty());
    }
}
