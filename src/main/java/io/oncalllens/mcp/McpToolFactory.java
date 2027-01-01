package io.oncalllens.mcp;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import io.oncalllens.config.AppConfig;
import io.oncalllens.json.Jsons;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.tools.OpsFacade;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class McpToolFactory {
    private final OpsFacade facade;
    private final AppConfig config;
    private final SecretRedactor redactor;

    public McpToolFactory(OpsFacade facade, AppConfig config, SecretRedactor redactor) {
        this.facade = facade;
        this.config = config;
        this.redactor = redactor;
    }

    public List<McpServerFeatures.SyncToolSpecification> tools() {
        List<McpServerFeatures.SyncToolSpecification> tools = new ArrayList<>();
        tools.add(read("list_connectors",
                "List configured connectors and whether each is enabled. Demo mode reports the sample connector.",
                ToolSchemas.empty(),
                args -> facade.listConnectors()));
        tools.add(read("list_active_alerts",
                "List active alerts across enabled alerting and observability providers. Filter by service, severity, and lookback minutes.",
                ToolSchemas.object(Map.of(
                        "service", ToolSchemas.string("Service name filter, e.g. checkout-api"),
                        "severity", ToolSchemas.string("Severity filter: critical, warning, info"),
                        "sinceMinutes", ToolSchemas.integer("Lookback window in minutes (default 360)"),
                        "limit", ToolSchemas.integer("Max alerts to return")
                ), List.of()),
                args -> facade.listActiveAlerts(str(args, "service"), str(args, "severity"), integer(args, "sinceMinutes"), integer(args, "limit"))));
        tools.add(read("get_incident",
                "Fetch an incident timeline, responders, and notes by id. Optionally restrict to one provider.",
                ToolSchemas.object(Map.of(
                        "id", ToolSchemas.string("Incident or alert id"),
                        "provider", ToolSchemas.string("Optional provider id such as pagerduty, opsgenie, or demo")
                ), List.of("id")),
                args -> facade.getIncident(str(args, "id"), str(args, "provider"))));
        tools.add(read("search_tickets",
                "Search support and incident tickets across Jira Service Management, Zendesk, and demo data.",
                ToolSchemas.object(Map.of(
                        "query", ToolSchemas.string("Free-text query"),
                        "service", ToolSchemas.string("Service name filter"),
                        "status", ToolSchemas.string("Ticket status filter"),
                        "sinceMinutes", ToolSchemas.integer("Only tickets updated in this lookback window")
                ), List.of()),
                args -> facade.searchTickets(str(args, "query"), str(args, "service"), str(args, "status"), integer(args, "sinceMinutes"))));
        tools.add(read("get_recent_errors",
                "Collect recent Sentry issues and Datadog or Loki error logs for a service and time window.",
                ToolSchemas.object(Map.of(
                        "service", ToolSchemas.string("Service name"),
                        "windowMinutes", ToolSchemas.integer("Lookback window in minutes (default 60)")
                ), List.of("service")),
                args -> facade.getRecentErrors(str(args, "service"), integer(args, "windowMinutes"))));
        tools.add(read("get_metrics_snapshot",
                "Return a compact metrics snapshot for a service from Grafana/Prometheus and/or Datadog.",
                ToolSchemas.object(Map.of(
                        "service", ToolSchemas.string("Service name"),
                        "windowMinutes", ToolSchemas.integer("Lookback window in minutes (default 60)")
                ), List.of("service")),
                args -> facade.getMetricsSnapshot(str(args, "service"), integer(args, "windowMinutes"))));
        tools.add(read("get_channel_history",
                "Read recent Slack (or demo) messages from an incident channel.",
                ToolSchemas.object(Map.of(
                        "channel", ToolSchemas.string("Channel name or id, e.g. inc-4821"),
                        "sinceMinutes", ToolSchemas.integer("Lookback window in minutes (default 120)")
                ), List.of("channel")),
                args -> facade.getChannelHistory(str(args, "channel"), integer(args, "sinceMinutes"))));
        tools.add(read("correlate_incident",
                "Gather alerts, incidents, errors, logs, metrics, deploys/changes, tickets, and chat around a time window into one compact summary.",
                ToolSchemas.object(Map.of(
                        "service", ToolSchemas.string("Service name"),
                        "windowMinutes", ToolSchemas.integer("Lookback window in minutes (default 90)"),
                        "incidentId", ToolSchemas.string("Optional incident id"),
                        "channel", ToolSchemas.string("Optional incident chat channel")
                ), List.of("service")),
                args -> facade.correlateIncident(str(args, "service"), integer(args, "windowMinutes"),
                        str(args, "incidentId"), str(args, "channel"))));
        tools.add(read("kb_search",
                "Search the local knowledge base of runbooks, postmortems, and docs. Returns ranked excerpts with sources.",
                ToolSchemas.object(Map.of(
                        "query", ToolSchemas.string("Search query"),
                        "limit", ToolSchemas.integer("Max hits (default 5)")
                ), List.of("query")),
                args -> facade.kbSearch(str(args, "query"), integer(args, "limit"))));
        tools.add(read("kb_ingest",
                "Re-ingest local markdown/PDF folders and optional Confluence pages into the local vector store.",
                ToolSchemas.empty(),
                args -> facade.kbIngest()));
        tools.add(read("suggest_root_causes",
                "Rank root-cause hypotheses for an incident or service. Each hypothesis includes confidence, evidence, cited runbooks or postmortems, and next checks. Never claims certainty.",
                ToolSchemas.object(Map.of(
                        "service", ToolSchemas.string("Service name"),
                        "incidentId", ToolSchemas.string("Optional incident id"),
                        "context", ToolSchemas.string("Optional extra context from the operator"),
                        "windowMinutes", ToolSchemas.integer("Lookback window in minutes (default 90)")
                ), List.of("service")),
                args -> facade.suggestRootCauses(str(args, "service"), str(args, "incidentId"),
                        str(args, "context"), integer(args, "windowMinutes"))));
        if (config.writesEnabled) {
            tools.add(write("acknowledge_alert",
                    "WRITE: Acknowledge an alert or incident. Disabled unless writesEnabled is true.",
                    ToolSchemas.object(Map.of(
                            "provider", ToolSchemas.string("Provider id: pagerduty, opsgenie, or demo"),
                            "alertId", ToolSchemas.string("Alert or incident id")
                    ), List.of("provider", "alertId")),
                    args -> facade.acknowledgeAlert(str(args, "provider"), str(args, "alertId"))));
            tools.add(write("add_incident_note",
                    "WRITE: Add a note to an incident. Disabled unless writesEnabled is true.",
                    ToolSchemas.object(Map.of(
                            "provider", ToolSchemas.string("Provider id"),
                            "incidentId", ToolSchemas.string("Incident id"),
                            "note", ToolSchemas.string("Note text")
                    ), List.of("provider", "incidentId", "note")),
                    args -> facade.addIncidentNote(str(args, "provider"), str(args, "incidentId"), str(args, "note"))));
            tools.add(write("comment_on_ticket",
                    "WRITE: Comment on a Jira or Zendesk ticket. Disabled unless writesEnabled is true.",
                    ToolSchemas.object(Map.of(
                            "provider", ToolSchemas.string("Provider id: jira, zendesk, or demo"),
                            "ticketId", ToolSchemas.string("Ticket id"),
                            "comment", ToolSchemas.string("Comment text")
                    ), List.of("provider", "ticketId", "comment")),
                    args -> facade.commentOnTicket(str(args, "provider"), str(args, "ticketId"), str(args, "comment"))));
        }
        return tools;
    }

    private McpServerFeatures.SyncToolSpecification read(String name, String description, Map<String, Object> schema,
                                                         Function<Map<String, Object>, Object> handler) {
        return spec(name, description, schema, handler, true);
    }

    private McpServerFeatures.SyncToolSpecification write(String name, String description, Map<String, Object> schema,
                                                          Function<Map<String, Object>, Object> handler) {
        return spec(name, description, schema, handler, false);
    }

    private McpServerFeatures.SyncToolSpecification spec(String name, String description, Map<String, Object> schema,
                                                         Function<Map<String, Object>, Object> handler, boolean readOnly) {
        McpSchema.Tool tool = McpSchema.Tool.builder(name, schema)
                .description(description)
                .annotations(McpSchema.ToolAnnotations.builder()
                        .readOnlyHint(readOnly)
                        .destructiveHint(!readOnly)
                        .openWorldHint(true)
                        .build())
                .build();
        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> {
                    try {
                        Map<String, Object> args = request.arguments() == null ? Map.of() : request.arguments();
                        Object result = handler.apply(args);
                        return McpSchema.CallToolResult.builder()
                                .addTextContent(Jsons.pretty(result))
                                .build();
                    } catch (Exception e) {
                        return McpSchema.CallToolResult.builder()
                                .isError(true)
                                .addTextContent(redactor.redact(e.getMessage() == null ? e.toString() : e.getMessage()))
                                .build();
                    }
                })
                .build();
    }

    static String str(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value);
    }

    static Integer integer(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n.intValue();
        }
        String s = String.valueOf(value);
        if (s.isBlank()) {
            return null;
        }
        return Integer.parseInt(s);
    }
}
