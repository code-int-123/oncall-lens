package io.oncalllens.connector.mcp;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.client.transport.ServerParameters;
import io.modelcontextprotocol.client.transport.StdioClientTransport;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.spec.McpSchema;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.api.ConnectorDescriptor;
import io.oncalllens.connector.api.Health;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.KbDocument;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.api.model.TraceEvent;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Optional connector that mounts another MCP server's tools and resources as a data source.
 * Read tools are mapped onto the connector SPI. The remote server is never given write access through this proxy.
 */
public final class McpProxyConnector implements OpsConnector, AutoCloseable {
    private final AppConfig.McpProxyConfig config;
    private McpSyncClient client;
    private Set<String> tools = Set.of();
    private String startupError;

    public McpProxyConnector(AppConfig.McpProxyConfig config) {
        this.config = config;
    }

    @Override public String id() { return config.id; }
    @Override public String displayName() {
        return AppConfig.notBlank(config.displayName) ? config.displayName : config.id;
    }
    @Override public boolean enabled() {
        return config.enabled && AppConfig.notBlank(config.id)
                && (AppConfig.notBlank(config.url) || AppConfig.notBlank(config.command));
    }

    @Override
    public Set<Capability> capabilities() {
        ensure();
        EnumSet<Capability> caps = EnumSet.noneOf(Capability.class);
        if (tools.contains("list_active_alerts")) caps.add(Capability.ALERTS);
        if (tools.contains("get_incident")) caps.add(Capability.INCIDENTS);
        if (tools.contains("search_tickets")) caps.add(Capability.TICKETS);
        if (tools.contains("get_recent_errors")) caps.add(Capability.ERRORS);
        if (tools.contains("get_channel_history")) caps.add(Capability.CHAT);
        if (tools.contains("what_changed")) caps.add(Capability.CHANGES);
        if (tools.contains("search_traces")) caps.add(Capability.TRACES);
        if (tools.contains("kb_search") || hasResources()) caps.add(Capability.KNOWLEDGE);
        return caps;
    }

    @Override
    public ConnectorDescriptor descriptor() {
        return new ConnectorDescriptor(id(), displayName(), "0.6.0", "1.0.0", capabilities(),
                io.oncalllens.connector.api.ConfigSchema.empty(), "mcp-proxy");
    }

    @Override
    public Health health() {
        ensure();
        if (startupError != null) {
            return Health.down(startupError);
        }
        return Health.ok("remote tools: " + tools.size());
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        JsonNode root = call("list_active_alerts", Map.of(
                "service", query == null || query.service() == null ? "" : query.service(),
                "limit", query == null ? 50 : query.limit()
        ));
        List<Alert> alerts = new ArrayList<>();
        for (JsonNode node : array(root, "alerts")) {
            alerts.add(new Alert(
                    text(node, "id"), id(), text(node, "title"), text(node, "service"),
                    text(node, "severity"), text(node, "status"),
                    ConnectorSupport.parseInstant(text(node, "startedAt")), text(node, "url"), Map.of()));
        }
        return alerts;
    }

    @Override
    public Optional<Incident> getIncident(String id) {
        JsonNode root = call("get_incident", Map.of("id", id == null ? "" : id));
        for (JsonNode node : array(root, "incidents")) {
            return Optional.of(new Incident(
                    text(node, "id"), id(), text(node, "title"), text(node, "service"),
                    text(node, "severity"), text(node, "status"),
                    ConnectorSupport.parseInstant(text(node, "startedAt")),
                    List.of(), List.of(), List.of(), text(node, "url")));
        }
        return Optional.empty();
    }

    @Override
    public List<Ticket> searchTickets(Queries.TicketQuery query) {
        JsonNode root = call("search_tickets", Map.of("query", query == null || query.query() == null ? "" : query.query()));
        List<Ticket> tickets = new ArrayList<>();
        for (JsonNode node : array(root, "tickets")) {
            tickets.add(new Ticket(
                    text(node, "id"), id(), text(node, "title"), text(node, "status"), text(node, "service"),
                    text(node, "priority"), ConnectorSupport.parseInstant(text(node, "updatedAt")),
                    text(node, "url"), text(node, "snippet")));
        }
        return tickets;
    }

    @Override
    public List<ErrorIssue> recentErrors(Queries.ErrorQuery query) {
        JsonNode root = call("get_recent_errors", Map.of("service", query == null || query.service() == null ? "" : query.service()));
        List<ErrorIssue> errors = new ArrayList<>();
        JsonNode list = root == null ? null : root.get("errors");
        if (list != null && list.isArray()) {
            for (JsonNode node : list) {
                errors.add(new ErrorIssue(
                        text(node, "id"), id(), text(node, "title"), text(node, "service"), text(node, "culprit"),
                        node.path("count").asInt(0), ConnectorSupport.parseInstant(text(node, "lastSeen")),
                        text(node, "url"), text(node, "sample")));
            }
        }
        return errors;
    }

    @Override
    public List<LogLine> recentLogs(Queries.ErrorQuery query) {
        JsonNode root = call("get_recent_errors", Map.of("service", query == null || query.service() == null ? "" : query.service()));
        List<LogLine> logs = new ArrayList<>();
        for (JsonNode node : array(root, "logs")) {
            logs.add(new LogLine(ConnectorSupport.parseInstant(text(node, "at")), text(node, "service"),
                    text(node, "level"), text(node, "message"), id()));
        }
        return logs;
    }

    @Override
    public List<ChatMessage> channelHistory(String channel, Instant since, int limit) {
        JsonNode root = call("get_channel_history", Map.of("channel", channel == null ? "" : channel));
        List<ChatMessage> messages = new ArrayList<>();
        for (JsonNode node : array(root, "messages")) {
            messages.add(new ChatMessage(ConnectorSupport.parseInstant(text(node, "at")), text(node, "channel"),
                    text(node, "user"), text(node, "text")));
        }
        return messages;
    }

    @Override
    public List<ChangeEvent> recentChanges(Queries.ChangeQuery query) {
        String service = query == null || query.service() == null ? "" : query.service();
        JsonNode root = call("what_changed", Map.of("service", service, "services", service));
        List<ChangeEvent> changes = new ArrayList<>();
        for (JsonNode node : array(root, "changes")) {
            changes.add(new ChangeEvent(text(node, "id"), id(), text(node, "service"), text(node, "kind"),
                    text(node, "summary"), ConnectorSupport.parseInstant(text(node, "at")), text(node, "actor")));
        }
        return changes;
    }

    @Override
    public List<TraceEvent> searchTraces(Queries.TraceQuery query) {
        JsonNode root = call("search_traces", Map.of("service", query == null || query.service() == null ? "" : query.service()));
        List<TraceEvent> traces = new ArrayList<>();
        for (JsonNode node : array(root, "traces")) {
            traces.add(new TraceEvent(text(node, "traceId"), id(), text(node, "service"), text(node, "name"),
                    ConnectorSupport.parseInstant(text(node, "startedAt")), node.path("durationMs").asLong(0),
                    node.path("error").asBoolean(false), text(node, "ref")));
        }
        return traces;
    }

    @Override
    public List<KbDocument> fetchKnowledge() {
        ensure();
        if (client == null) {
            return List.of();
        }
        List<KbDocument> docs = new ArrayList<>();
        try {
            McpSchema.ListResourcesResult resources = client.listResources();
            if (resources != null && resources.resources() != null) {
                for (McpSchema.Resource resource : resources.resources()) {
                    String text = "";
                    try {
                        McpSchema.ReadResourceResult read = client.readResource(new McpSchema.ReadResourceRequest(resource.uri()));
                        if (read != null && read.contents() != null) {
                            text = read.contents().stream()
                                    .filter(McpSchema.TextResourceContents.class::isInstance)
                                    .map(content -> ((McpSchema.TextResourceContents) content).text())
                                    .collect(Collectors.joining("\n"));
                        }
                    } catch (RuntimeException ignored) {
                        text = resource.description() == null ? "" : resource.description();
                    }
                    docs.add(new KbDocument(resource.uri(), id(), resource.name(), resource.uri(), text, List.of()));
                }
            }
        } catch (RuntimeException ignored) {
            // Remote server may not expose resources.
        }
        return docs;
    }

    private boolean hasResources() {
        try {
            ensure();
            return client != null && client.listResources() != null
                    && client.listResources().resources() != null
                    && !client.listResources().resources().isEmpty();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private JsonNode call(String tool, Map<String, Object> args) {
        ensure();
        if (client == null || !tools.contains(tool)) {
            return Jsons.parse("{}");
        }
        Map<String, Object> clean = new java.util.LinkedHashMap<>();
        args.forEach((key, value) -> {
            if (value != null && !(value instanceof String s && s.isBlank())) {
                clean.put(key, value);
            }
        });
        McpSchema.CallToolResult result = client.callTool(new McpSchema.CallToolRequest(tool, clean));
        String text = "";
        if (result != null && result.content() != null) {
            text = result.content().stream()
                    .filter(McpSchema.TextContent.class::isInstance)
                    .map(content -> ((McpSchema.TextContent) content).text())
                    .collect(Collectors.joining("\n"));
        }
        if (result != null && Boolean.TRUE.equals(result.isError())) {
            throw new IllegalStateException(id() + " remote tool " + tool + " failed: " + text);
        }
        if (text == null || text.isBlank()) {
            return Jsons.parse("{}");
        }
        try {
            return Jsons.parse(text);
        } catch (RuntimeException e) {
            return Jsons.parse("{}");
        }
    }

    private synchronized void ensure() {
        if (client != null || startupError != null || !enabled()) {
            return;
        }
        try {
            if (AppConfig.notBlank(config.url)) {
                var builder = HttpClientStreamableHttpTransport.builder(config.url).endpoint("/mcp");
                if (AppConfig.notBlank(config.token)) {
                    builder.httpRequestCustomizer((request, method, uri, body, context) ->
                            request.header("Authorization", "Bearer " + config.token));
                }
                client = McpClient.sync(builder.build()).requestTimeout(Duration.ofSeconds(30)).build();
            } else {
                List<String> args = config.args == null ? List.of() : config.args;
                ServerParameters params = ServerParameters.builder(config.command).args(args).build();
                StdioClientTransport transport = new StdioClientTransport(params, McpJsonDefaults.getMapper());
                client = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(30)).build();
            }
            client.initialize();
            tools = client.listTools().tools().stream().map(McpSchema.Tool::name).collect(Collectors.toSet());
        } catch (RuntimeException e) {
            startupError = e.getMessage();
            client = null;
        }
    }

    private static List<JsonNode> array(JsonNode root, String field) {
        List<JsonNode> out = new ArrayList<>();
        if (root == null) {
            return out;
        }
        JsonNode node = root.get(field);
        if (node != null && node.isArray()) {
            node.forEach(out::add);
        }
        return out;
    }

    private static String text(JsonNode node, String field) {
        return Jsons.text(node, field);
    }

    @Override
    public void close() {
        if (client != null) {
            try {
                client.closeGracefully();
            } catch (RuntimeException ignored) {
            }
        }
    }
}
