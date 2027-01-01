package io.oncalllens.connector;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.confluence.ConfluenceConnector;
import io.oncalllens.connector.datadog.DatadogConnector;
import io.oncalllens.connector.demo.DemoConnector;
import io.oncalllens.connector.grafana.GrafanaConnector;
import io.oncalllens.connector.jira.JiraConnector;
import io.oncalllens.connector.opsgenie.OpsgenieConnector;
import io.oncalllens.connector.pagerduty.PagerDutyConnector;
import io.oncalllens.connector.sentry.SentryConnector;
import io.oncalllens.connector.slack.SlackConnector;
import io.oncalllens.connector.servicenow.ServiceNowConnector;
import io.oncalllens.connector.zendesk.ZendeskConnector;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.model.Models.ConnectorStatus;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class ConnectorRegistry {
    private final List<OpsConnector> connectors = new ArrayList<>();

    public ConnectorRegistry(AppConfig config, JsonHttp http, Clock clock) {
        if (config.demo) {
            connectors.add(new DemoConnector(clock));
            return;
        }
        add(new PagerDutyConnector(config.pagerduty, http));
        add(new OpsgenieConnector(config.opsgenie, http));
        add(new SentryConnector(config.sentry, http));
        add(new GrafanaConnector(config.grafana, http));
        add(new DatadogConnector(config.datadog, http));
        add(new JiraConnector(config.jira, http));
        add(new ZendeskConnector(config.zendesk, http));
        add(new SlackConnector(config.slack, http));
        add(new ConfluenceConnector(config.confluence, http));
        add(new ServiceNowConnector(config.servicenow, http));
    }

    private void add(OpsConnector connector) {
        if (connector.enabled()) {
            connectors.add(connector);
        }
    }

    public List<OpsConnector> all() {
        return List.copyOf(connectors);
    }

    public List<OpsConnector> with(Capability capability) {
        return connectors.stream().filter(c -> c.capabilities().contains(capability)).toList();
    }

    public Optional<OpsConnector> find(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return connectors.stream().filter(c -> c.id().equalsIgnoreCase(id)).findFirst();
    }

    public List<ConnectorStatus> statuses(AppConfig config) {
        List<ConnectorStatus> statuses = new ArrayList<>();
        if (config.demo) {
            OpsConnector demo = connectors.getFirst();
            statuses.add(new ConnectorStatus(demo.id(), demo.displayName(), true,
                    demo.capabilities().stream().map(Enum::name).toList(),
                    "Demo mode: invented LumenCart data, no external accounts."));
            return statuses;
        }
        statuses.add(status("pagerduty", "PagerDuty", config.pagerduty.enabled()));
        statuses.add(status("opsgenie", "Opsgenie", config.opsgenie.enabled()));
        statuses.add(status("sentry", "Sentry", config.sentry.enabled()));
        statuses.add(status("grafana", "Grafana", config.grafana.enabled()));
        statuses.add(status("datadog", "Datadog", config.datadog.enabled()));
        statuses.add(status("jira", "Jira Service Management", config.jira.enabled()));
        statuses.add(status("zendesk", "Zendesk", config.zendesk.enabled()));
        statuses.add(status("slack", "Slack", config.slack.enabled()));
        statuses.add(status("confluence", "Confluence", config.confluence.enabled()));
        statuses.add(status("servicenow", "ServiceNow", config.servicenow.enabled()));
        return statuses;
    }

    private ConnectorStatus status(String id, String name, boolean enabled) {
        Optional<OpsConnector> found = find(id);
        List<String> caps = found.map(c -> c.capabilities().stream().map(Enum::name).toList()).orElse(List.of());
        return new ConnectorStatus(id, name, enabled, caps,
                enabled ? "Enabled from credentials" : "Disabled until credentials are configured");
    }
}
