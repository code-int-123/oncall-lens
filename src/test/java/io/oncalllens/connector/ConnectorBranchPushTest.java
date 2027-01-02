package io.oncalllens.connector;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.pagerduty.PagerDutyConnector;
import io.oncalllens.connector.zendesk.ZendeskConnector;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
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

    @Test
    void filtersDeduperPriorityAndTimestampsCoverRemainingBranches() {
        Instant now = Instant.parse("2026-12-01T00:10:00Z");
        Alert alert = new Alert("A1", "pagerduty", "checkout latency", "checkout-api", "high", "triggered", now, "", Map.of());
        assertTrue(Filters.alertMatches(alert, null));
        assertFalse(Filters.alertMatches(alert, new Queries.AlertQuery("payments-api", null, null, null, 10)));
        assertFalse(Filters.alertMatches(alert, new Queries.AlertQuery(null, "low", null, null, 10)));
        assertFalse(Filters.alertMatches(alert, new Queries.AlertQuery(null, null, now.plusSeconds(400), null, 10)));
        assertFalse(Filters.alertMatches(alert, new Queries.AlertQuery(null, null, null, now.minusSeconds(400), 10)));
        assertTrue(Filters.alertMatches(alert, new Queries.AlertQuery("checkout", "high", now.minusSeconds(60), now.plusSeconds(60), 10)));
        Ticket ticket = new Ticket("T1", "jira", "checkout spinner", "open", "checkout-api", "high", now, "", "pay failed");
        assertTrue(Filters.ticketMatches(ticket, null));
        assertFalse(Filters.ticketMatches(ticket, new Queries.TicketQuery("payments-api", null, null, null, 10)));
        assertFalse(Filters.ticketMatches(ticket, new Queries.TicketQuery(null, "closed", null, null, 10)));
        assertFalse(Filters.ticketMatches(ticket, new Queries.TicketQuery(null, null, "unrelated", null, 10)));
        assertFalse(Filters.ticketMatches(ticket, new Queries.TicketQuery(null, null, null, now.plusSeconds(60), 10)));
        assertTrue(Filters.inWindow(null, now, now));
        assertFalse(Filters.inWindow(now, now.plusSeconds(1), null));
        assertFalse(Filters.inWindow(now, null, now.minusSeconds(1)));
        assertTrue(Filters.serviceMatches("checkout-api", null));
        assertTrue(Filters.serviceMatches("checkout-api", "checkout"));
        assertFalse(Filters.serviceMatches(null, "checkout"));

        assertTrue(AlertDeduper.dedupe(null).isEmpty());
        assertTrue(AlertDeduper.dedupe(List.of()).isEmpty());
        Alert blankProvider = new Alert("A2", null, "checkout latency", "checkout-api", "high", "triggered", now, "", null);
        List<Alert> deduped = AlertDeduper.dedupe(Arrays.asList(null, alert, blankProvider));
        assertEquals(2, deduped.size());
        Alert later = new Alert("A3", "opsgenie", "checkout latency", "checkout-api", "high", "triggered", null, "", Map.of("k", "v"));
        assertEquals(1, AlertDeduper.dedupe(List.of(alert, later)).size());

        assertFalse(AlertPriority.maintenanceOrSilenced(null));
        Alert muted = new Alert("A4", "pagerduty", "muted page", "checkout-api", null, null, now, "", Map.of());
        Alert silenced = new Alert("A5", "pagerduty", "disk", "checkout-api", "p2", "silenced", now, "", Map.of());
        Alert suppressed = new Alert("A6", "pagerduty", "cpu", "checkout-api", "medium", "suppressed", now, "", Map.of());
        Alert critical = new Alert("A7", "pagerduty", "down", "checkout-api", "critical", "triggered", now, "", Map.of());
        Alert blank = new Alert("A8", "pagerduty", "note", "checkout-api", "  ", "open", now, "", Map.of());
        Alert low = new Alert("A9", "pagerduty", "info", "checkout-api", "low", "open", now, "", Map.of());
        assertTrue(AlertPriority.maintenanceOrSilenced(muted));
        assertTrue(AlertPriority.maintenanceOrSilenced(silenced));
        assertTrue(AlertPriority.maintenanceOrSilenced(suppressed));
        assertEquals(3, AlertPriority.active(List.of(muted, critical, blank, low)).size());
        assertEquals(3, AlertPriority.flagged(List.of(muted, silenced, suppressed, critical)).size());
        assertTrue(AlertPriority.active(null).isEmpty());
        assertTrue(AlertPriority.flagged(null).isEmpty());
        assertEquals(3, AlertPriority.severityRank(critical));
        assertEquals(2, AlertPriority.severityRank(silenced));
        assertEquals(1, AlertPriority.severityRank(blank));
        assertEquals(0, AlertPriority.severityRank(low));
        assertEquals(1, AlertPriority.severityRank(null));

        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), ConnectorSupport.parseInstant("2026-12-01T00:00:00+0000"));
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), ConnectorSupport.parseInstant("2026-12-01T00:00:00+00:00"));
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), ConnectorSupport.parseInstant("2026-12-01T00:00:00Z[UTC]"));
        assertEquals(Instant.ofEpochSecond(1_700_000_000L), ConnectorSupport.parseInstant("1700000000"));
        assertEquals(Instant.ofEpochMilli(1_700_000_000_000L), ConnectorSupport.parseInstant("1700000000000"));
        assertEquals("unknown", ConnectorSupport.severityFromUrgency(null));

        AppConfig config = new AppConfig();
        config.demo = true;
        ConnectorRegistry registry = new ConnectorRegistry(config, new JsonHttp(new FixtureTransport(), new SecretRedactor()), Clock.systemUTC());
        assertTrue(registry.find(null).isEmpty());
        assertTrue(registry.find(" ").isEmpty());
        registry.close();
    }
}
