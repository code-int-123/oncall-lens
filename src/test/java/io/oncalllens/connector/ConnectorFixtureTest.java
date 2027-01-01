package io.oncalllens.connector;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.confluence.ConfluenceConnector;
import io.oncalllens.connector.datadog.DatadogConnector;
import io.oncalllens.connector.grafana.GrafanaConnector;
import io.oncalllens.connector.jira.JiraConnector;
import io.oncalllens.connector.opsgenie.OpsgenieConnector;
import io.oncalllens.connector.pagerduty.PagerDutyConnector;
import io.oncalllens.connector.sentry.SentryConnector;
import io.oncalllens.connector.slack.SlackConnector;
import io.oncalllens.connector.zendesk.ZendeskConnector;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectorFixtureTest {
    private final SecretRedactor redactor = new SecretRedactor();

    @Test
    void pagerDutyListsAndLoadsIncident() {
        FixtureTransport transport = new FixtureTransport()
                .on("GET", "/incidents?", "/fixtures/pagerduty-incidents.json")
                .on("GET", "/incidents/PINC4821/notes", "/fixtures/pagerduty-notes.json")
                .on("GET", "/incidents/PINC4821/log_entries", "/fixtures/pagerduty-logs.json")
                .on("GET", "/incidents/PINC4821", "/fixtures/pagerduty-incident.json");
        AppConfig.PagerDuty config = new AppConfig.PagerDuty();
        config.apiToken = "pd-token";
        PagerDutyConnector connector = new PagerDutyConnector(config, new JsonHttp(transport, redactor));

        List<Alert> alerts = connector.listAlerts(Queries.AlertQuery.defaults());
        assertEquals(1, alerts.size());
        assertEquals("checkout-api", alerts.getFirst().service());
        var incident = connector.getIncident("PINC4821").orElseThrow();
        assertEquals("alex@examplecorp.com", incident.responders().getFirst());
        assertTrue(incident.notes().getFirst().contains("Redis pool"));
        assertFalse(incident.timeline().isEmpty());
    }

    @Test
    void opsgenieSentryGrafanaDatadogParseFixtures() {
        AppConfig.Opsgenie og = new AppConfig.Opsgenie();
        og.apiKey = "og-key";
        var opsgenie = new OpsgenieConnector(og, new JsonHttp(
                new FixtureTransport().on("GET", "/v2/alerts", "/fixtures/opsgenie-alerts.json"), redactor));
        assertEquals("payments-api", opsgenie.listAlerts(Queries.AlertQuery.defaults()).getFirst().service());

        AppConfig.Sentry sentryCfg = new AppConfig.Sentry();
        sentryCfg.authToken = "sentry-token";
        sentryCfg.organization = "lumencart";
        var sentry = new SentryConnector(sentryCfg, new JsonHttp(
                new FixtureTransport().on("GET", "/issues/", "/fixtures/sentry-issues.json"), redactor));
        assertTrue(sentry.recentErrors(new Queries.ErrorQuery("checkout-api", null, null, 10)).getFirst().title()
                .contains("RedisTimeoutException"));

        AppConfig.Grafana grafanaCfg = new AppConfig.Grafana();
        grafanaCfg.url = "https://grafana.examplecorp.com";
        grafanaCfg.token = "graf-token";
        var grafana = new GrafanaConnector(grafanaCfg, new JsonHttp(
                new FixtureTransport().on("GET", "/api/alertmanager", "/fixtures/grafana-alerts.json"), redactor));
        assertEquals("checkout-api", grafana.listAlerts(Queries.AlertQuery.defaults()).getFirst().service());

        AppConfig.Datadog dd = new AppConfig.Datadog();
        dd.apiKey = "dd-api";
        dd.appKey = "dd-app";
        var datadog = new DatadogConnector(dd, new JsonHttp(
                new FixtureTransport().on("GET", "/api/v1/monitor", "/fixtures/datadog-monitors.json"), redactor));
        assertEquals("critical", datadog.listAlerts(Queries.AlertQuery.defaults()).getFirst().severity());
    }

    @Test
    void ticketingSlackAndConfluenceParseFixtures() {
        AppConfig.Jira jiraCfg = new AppConfig.Jira();
        jiraCfg.baseUrl = "https://jira.examplecorp.com";
        jiraCfg.email = "oncall@examplecorp.com";
        jiraCfg.apiToken = "jira-token";
        var jira = new JiraConnector(jiraCfg, new JsonHttp(
                new FixtureTransport().on("GET", "/rest/api/3/search/jql", "/fixtures/jira-search.json"), redactor));
        assertEquals("JSM-331", jira.searchTickets(new Queries.TicketQuery("checkout", "checkout-api", null, null, 10))
                .getFirst().id());

        AppConfig.Zendesk zd = new AppConfig.Zendesk();
        zd.subdomain = "lumencart";
        zd.email = "support@examplecorp.com";
        zd.apiToken = "zd-token";
        var zendesk = new ZendeskConnector(zd, new JsonHttp(
                new FixtureTransport().on("GET", "/api/v2/search.json", "/fixtures/zendesk-search.json"), redactor));
        assertTrue(zendesk.searchTickets(new Queries.TicketQuery("checkout", null, null, null, 10)).getFirst().title()
                .contains("Checkout spinner"));

        AppConfig.Slack slackCfg = new AppConfig.Slack();
        slackCfg.botToken = "xoxb-test-token";
        var slack = new SlackConnector(slackCfg, new JsonHttp(
                new FixtureTransport().on("GET", "conversations.history", "/fixtures/slack-history.json"), redactor));
        assertTrue(slack.channelHistory("C123", Instant.parse("2024-01-01T00:00:00Z"), 10).getFirst().text()
                .contains("PD-4821"));

        AppConfig.Confluence cf = new AppConfig.Confluence();
        cf.baseUrl = "https://confluence.examplecorp.com";
        cf.email = "docs@examplecorp.com";
        cf.apiToken = "cf-token";
        var confluence = new ConfluenceConnector(cf, new JsonHttp(
                new FixtureTransport().on("GET", "/wiki/rest/api/content/search", "/fixtures/confluence-search.json"),
                redactor));
        assertTrue(confluence.fetchKnowledge().getFirst().text().contains("Redis pool"));
    }
}
