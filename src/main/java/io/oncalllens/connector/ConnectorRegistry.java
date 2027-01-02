package io.oncalllens.connector;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.confluence.ConfluenceConnector;
import io.oncalllens.connector.datadog.DatadogConnector;
import io.oncalllens.connector.demo.DemoConnector;
import io.oncalllens.connector.grafana.GrafanaConnector;
import io.oncalllens.connector.jira.JiraConnector;
import io.oncalllens.connector.mcp.McpProxyConnector;
import io.oncalllens.connector.opsgenie.OpsgenieConnector;
import io.oncalllens.connector.pagerduty.PagerDutyConnector;
import io.oncalllens.connector.plugin.GuardedConnector;
import io.oncalllens.connector.plugin.LoadedPlugin;
import io.oncalllens.connector.plugin.PluginLoader;
import io.oncalllens.connector.sentry.SentryConnector;
import io.oncalllens.connector.servicenow.ServiceNowConnector;
import io.oncalllens.connector.slack.SlackConnector;
import io.oncalllens.connector.yaml.YamlHttpConnector;
import io.oncalllens.connector.zendesk.ZendeskConnector;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.model.Models.ConnectorStatus;
import io.oncalllens.security.OAuthRefreshService;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.TokenVault;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public final class ConnectorRegistry implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(ConnectorRegistry.class);

    private final List<OpsConnector> connectors = new ArrayList<>();
    private final PluginLoader plugins = new PluginLoader();
    private final List<LoadedPlugin> loadedPlugins = new ArrayList<>();
    private final PiiRedactor pii;
    private TokenVault oauthVault;

    public ConnectorRegistry(AppConfig config, JsonHttp http, Clock clock) {
        this(config, http, clock, null);
    }

    public ConnectorRegistry(AppConfig config, JsonHttp http, Clock clock, PiiRedactor pii) {
        this.pii = pii;
        if (config.demo) {
            connectors.add(new DemoConnector(clock));
        } else {
            OAuthRefreshService pagerOauth = null;
            if (config.pagerduty.oauth != null && config.pagerduty.oauth.enabled()) {
                oauthVault = new TokenVault(config);
                pagerOauth = new OAuthRefreshService(config, http, oauthVault);
            }
            add(new PagerDutyConnector(config.pagerduty, http, pagerOauth));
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
        loadExtensions(config, http, clock);
    }

    private void loadExtensions(AppConfig config, JsonHttp http, Clock clock) {
        Set<String> seen = new LinkedHashSet<>();
        connectors.forEach(c -> seen.add(c.id().toLowerCase()));
        for (OpsConnector connector : plugins.loadClasspath(config, clock)) {
            addExtension(connector, seen, "classpath");
        }
        for (OpsConnector connector : plugins.loadDirectory(config, clock)) {
            addExtension(connector, seen, "plugin");
        }
        loadedPlugins.addAll(plugins.loaded());
        for (AppConfig.HttpConnectorConfig yaml : config.httpConnectors) {
            YamlHttpConnector connector = new YamlHttpConnector(yaml, http);
            if (connector.enabled()) {
                addExtension(connector, seen, "yaml");
            }
        }
        for (AppConfig.McpProxyConfig proxy : config.mcpProxies) {
            McpProxyConnector connector = new McpProxyConnector(proxy);
            if (connector.enabled()) {
                addExtension(connector, seen, "mcp-proxy");
            }
        }
        for (LoadedPlugin plugin : loadedPlugins) {
            log.info("Connector plugin {} status={} sha256={} detail={}",
                    plugin.jar().isBlank() ? plugin.provider() : plugin.jar(),
                    plugin.status(), plugin.sha256(), plugin.detail());
        }
    }

    private void addExtension(OpsConnector connector, Set<String> seen, String origin) {
        String id = connector.id() == null ? "" : connector.id().toLowerCase();
        if (id.isBlank() || !seen.add(id)) {
            log.warn("Skipping {} connector with duplicate or blank id '{}'", origin, connector.id());
            return;
        }
        connectors.add(new GuardedConnector(connector, pii));
        log.info("Registered {} connector {} ({})", origin, connector.id(), connector.displayName());
    }

    private void add(OpsConnector connector) {
        if (connector.enabled()) {
            connectors.add(connector);
        }
    }

    public List<OpsConnector> all() {
        return List.copyOf(connectors);
    }

    public List<OpsConnector> with(io.oncalllens.connector.api.Capability capability) {
        return connectors.stream().filter(c -> c.capabilities().contains(capability)).toList();
    }

    public Optional<OpsConnector> find(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return connectors.stream().filter(c -> c.id().equalsIgnoreCase(id)).findFirst();
    }

    public List<LoadedPlugin> plugins() {
        return List.copyOf(loadedPlugins);
    }

    public List<ConnectorStatus> statuses(AppConfig config) {
        List<ConnectorStatus> statuses = new ArrayList<>();
        if (config.demo) {
            OpsConnector demo = connectors.getFirst();
            statuses.add(new ConnectorStatus(demo.id(), demo.displayName(), true,
                    demo.capabilities().stream().map(Enum::name).toList(),
                    "Demo mode: invented LumenCart data, no external accounts."));
        } else {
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
        }
        for (OpsConnector connector : connectors) {
            boolean builtin = statuses.stream().anyMatch(s -> s.id().equalsIgnoreCase(connector.id()));
            if (builtin) {
                continue;
            }
            String health = connector.health().status() + ": " + connector.health().message();
            statuses.add(new ConnectorStatus(connector.id(), connector.displayName(), connector.enabled(),
                    connector.capabilities().stream().map(Enum::name).toList(),
                    connector.descriptor().origin() + "; " + health));
        }
        return statuses;
    }

    private ConnectorStatus status(String id, String name, boolean enabled) {
        Optional<OpsConnector> found = find(id);
        List<String> caps = found.map(c -> c.capabilities().stream().map(Enum::name).toList()).orElse(List.of());
        return new ConnectorStatus(id, name, enabled, caps,
                enabled ? "Enabled from credentials" : "Disabled until credentials are configured");
    }

    @Override
    public void close() {
        for (OpsConnector connector : connectors) {
            OpsConnector target = connector instanceof GuardedConnector guarded ? guarded.delegate() : connector;
            if (target instanceof AutoCloseable closeable) {
                try {
                    closeable.close();
                } catch (Exception ignored) {
                }
            }
        }
        plugins.close();
        if (oauthVault != null) {
            oauthVault.close();
        }
    }
}
