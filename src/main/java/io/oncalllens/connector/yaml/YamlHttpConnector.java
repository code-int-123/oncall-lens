package io.oncalllens.connector.yaml;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.api.ConfigField;
import io.oncalllens.connector.api.ConfigSchema;
import io.oncalllens.connector.api.ConnectorDescriptor;
import io.oncalllens.connector.api.Health;
import io.oncalllens.connector.api.Page;
import io.oncalllens.connector.api.Pages;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.RateLimiter;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.KbDocument;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.MetricPoint;
import io.oncalllens.connector.api.model.MetricSnapshot;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.api.model.TraceEvent;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.JsonPath;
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

/**
 * Declarative HTTP connector. YAML supplies the base URL, auth, endpoints, JSONPath mappings, and pagination.
 */
public final class YamlHttpConnector implements OpsConnector {
    private final AppConfig.HttpConnectorConfig config;
    private final JsonHttp http;
    private final RateLimiter limiter;

    public YamlHttpConnector(AppConfig.HttpConnectorConfig config, JsonHttp http) {
        this.config = config;
        this.http = http;
        this.limiter = config.rateLimitPerSecond > 0
                ? new RateLimiter(config.rateLimitPerSecond, config.rateLimitBurst)
                : RateLimiter.unlimited();
    }

    @Override public String id() { return config.id; }
    @Override public String displayName() { return AppConfig.notBlank(config.displayName) ? config.displayName : config.id; }
    @Override public boolean enabled() { return config.enabled && AppConfig.notBlank(config.id) && AppConfig.notBlank(config.baseUrl); }

    @Override
    public Set<Capability> capabilities() {
        EnumSet<Capability> caps = EnumSet.noneOf(Capability.class);
        if (has("alerts")) caps.add(Capability.ALERTS);
        if (has("incidents") || has("incident")) caps.add(Capability.INCIDENTS);
        if (has("tickets")) caps.add(Capability.TICKETS);
        if (has("errors")) caps.add(Capability.ERRORS);
        if (has("logs")) caps.add(Capability.LOGS);
        if (has("metrics")) caps.add(Capability.METRICS);
        if (has("changes")) caps.add(Capability.CHANGES);
        if (has("traces")) caps.add(Capability.TRACES);
        if (has("chat")) caps.add(Capability.CHAT);
        if (has("knowledge")) caps.add(Capability.KNOWLEDGE);
        return caps;
    }

    @Override
    public ConnectorDescriptor descriptor() {
        return new ConnectorDescriptor(id(), displayName(), "0.5.0", "1.0.0", capabilities(), configSchema(), "yaml");
    }

    @Override
    public ConfigSchema configSchema() {
        return ConfigSchema.of(
                ConfigField.required("id", "Connector id"),
                new ConfigField("baseUrl", "url", true, false, "HTTP base URL", null),
                ConfigField.optional("auth.type", "none, bearer, basic, or header", "none")
        );
    }

    @Override
    public Health health() {
        if (!enabled()) {
            return Health.down("disabled");
        }
        try {
            fetch("health", Map.of());
            return Health.ok("reachable");
        } catch (RuntimeException e) {
            if (!has("health")) {
                return Health.ok("configured");
            }
            return Health.down(e.getMessage());
        }
    }

    @Override
    public List<Alert> listAlerts(Queries.AlertQuery query) {
        List<Alert> alerts = new ArrayList<>();
        for (JsonNode node : items("alerts", Map.of())) {
            alerts.add(new Alert(
                    field(node, "alerts", "id"),
                    id(),
                    field(node, "alerts", "title"),
                    field(node, "alerts", "service"),
                    field(node, "alerts", "severity"),
                    field(node, "alerts", "status"),
                    instant(field(node, "alerts", "startedAt")),
                    field(node, "alerts", "url"),
                    Map.of()
            ));
        }
        int limit = query == null || query.limit() <= 0 ? 50 : query.limit();
        return alerts.stream().limit(limit).toList();
    }

    @Override
    public Optional<Incident> getIncident(String id) {
        if (!has("incident") && !has("incidents")) {
            return Optional.empty();
        }
        String endpoint = has("incident") ? "incident" : "incidents";
        List<JsonNode> nodes = items(endpoint, Map.of("id", id == null ? "" : id));
        for (JsonNode node : nodes) {
            Incident incident = incident(node, endpoint);
            if (id == null || id.equals(incident.id()) || nodes.size() == 1) {
                return Optional.of(incident);
            }
        }
        return Optional.empty();
    }

    @Override
    public List<Incident> listIncidents(Queries.AlertQuery query) {
        List<Incident> incidents = new ArrayList<>();
        String endpoint = has("incidents") ? "incidents" : "incident";
        for (JsonNode node : items(endpoint, Map.of())) {
            incidents.add(incident(node, endpoint));
        }
        return incidents;
    }

    @Override
    public List<Ticket> searchTickets(Queries.TicketQuery query) {
        List<Ticket> tickets = new ArrayList<>();
        for (JsonNode node : items("tickets", Map.of())) {
            Ticket ticket = new Ticket(
                    field(node, "tickets", "id"),
                    id(),
                    field(node, "tickets", "title"),
                    field(node, "tickets", "status"),
                    field(node, "tickets", "service"),
                    field(node, "tickets", "priority"),
                    instant(field(node, "tickets", "updatedAt")),
                    field(node, "tickets", "url"),
                    field(node, "tickets", "snippet")
            );
            if (query != null && AppConfig.notBlank(query.query())
                    && !contains(ticket.title(), query.query())
                    && !contains(ticket.snippet(), query.query())
                    && !contains(ticket.id(), query.query())) {
                continue;
            }
            tickets.add(ticket);
        }
        return tickets;
    }

    @Override
    public List<ErrorIssue> recentErrors(Queries.ErrorQuery query) {
        List<ErrorIssue> errors = new ArrayList<>();
        for (JsonNode node : items("errors", Map.of())) {
            errors.add(new ErrorIssue(
                    field(node, "errors", "id"),
                    id(),
                    field(node, "errors", "title"),
                    field(node, "errors", "service"),
                    field(node, "errors", "culprit"),
                    integer(field(node, "errors", "count")),
                    instant(field(node, "errors", "lastSeen")),
                    field(node, "errors", "url"),
                    field(node, "errors", "sample")
            ));
        }
        return errors;
    }

    @Override
    public List<LogLine> recentLogs(Queries.ErrorQuery query) {
        List<LogLine> logs = new ArrayList<>();
        for (JsonNode node : items("logs", Map.of())) {
            logs.add(new LogLine(
                    instant(field(node, "logs", "at")),
                    field(node, "logs", "service"),
                    field(node, "logs", "level"),
                    field(node, "logs", "message"),
                    id()
            ));
        }
        return logs;
    }

    @Override
    public Optional<MetricSnapshot> metricsSnapshot(Queries.MetricQuery query) {
        if (!has("metrics")) {
            return Optional.empty();
        }
        List<MetricPoint> points = new ArrayList<>();
        Instant now = Instant.now();
        for (JsonNode node : items("metrics", Map.of())) {
            points.add(new MetricPoint(
                    field(node, "metrics", "name"),
                    decimal(field(node, "metrics", "value")),
                    field(node, "metrics", "unit"),
                    instant(field(node, "metrics", "at")) == null ? now : instant(field(node, "metrics", "at"))
            ));
        }
        String service = query == null ? "" : query.service();
        return Optional.of(new MetricSnapshot(service, id(), query == null ? null : query.since(),
                query == null ? null : query.until(), points, points.size() + " points"));
    }

    @Override
    public List<ChangeEvent> recentChanges(Queries.ChangeQuery query) {
        List<ChangeEvent> changes = new ArrayList<>();
        for (JsonNode node : items("changes", Map.of())) {
            changes.add(new ChangeEvent(
                    field(node, "changes", "id"),
                    id(),
                    field(node, "changes", "service"),
                    field(node, "changes", "kind"),
                    field(node, "changes", "summary"),
                    instant(field(node, "changes", "at")),
                    field(node, "changes", "actor")
            ));
        }
        return changes;
    }

    @Override
    public List<ChatMessage> channelHistory(String channel, Instant since, int limit) {
        List<ChatMessage> messages = new ArrayList<>();
        for (JsonNode node : items("chat", Map.of("channel", channel == null ? "" : channel))) {
            messages.add(new ChatMessage(
                    instant(field(node, "chat", "at")),
                    field(node, "chat", "channel"),
                    field(node, "chat", "user"),
                    field(node, "chat", "text")
            ));
        }
        return messages;
    }

    @Override
    public List<KbDocument> fetchKnowledge() {
        List<KbDocument> docs = new ArrayList<>();
        for (JsonNode node : items("knowledge", Map.of())) {
            docs.add(new KbDocument(
                    field(node, "knowledge", "id"),
                    id(),
                    field(node, "knowledge", "title"),
                    field(node, "knowledge", "path"),
                    field(node, "knowledge", "text"),
                    List.of()
            ));
        }
        return docs;
    }

    @Override
    public List<TraceEvent> searchTraces(Queries.TraceQuery query) {
        List<TraceEvent> traces = new ArrayList<>();
        for (JsonNode node : items("traces", Map.of())) {
            traces.add(trace(node));
        }
        return traces;
    }

    @Override
    public Optional<TraceEvent> getTrace(String traceId) {
        return searchTraces(null).stream().filter(t -> traceId != null && traceId.equals(t.traceId())).findFirst();
    }

    private Incident incident(JsonNode node, String endpoint) {
        return new Incident(
                field(node, endpoint, "id"),
                id(),
                field(node, endpoint, "title"),
                field(node, endpoint, "service"),
                field(node, endpoint, "severity"),
                field(node, endpoint, "status"),
                instant(field(node, endpoint, "startedAt")),
                List.of(),
                List.of(),
                List.of(),
                field(node, endpoint, "url")
        );
    }

    private TraceEvent trace(JsonNode node) {
        return new TraceEvent(
                field(node, "traces", "traceId"),
                id(),
                field(node, "traces", "service"),
                field(node, "traces", "name"),
                instant(field(node, "traces", "startedAt")),
                longValue(field(node, "traces", "durationMs")),
                Boolean.parseBoolean(field(node, "traces", "error")),
                field(node, "traces", "ref")
        );
    }

    private List<JsonNode> items(String endpointName, Map<String, String> vars) {
        if (!has(endpointName)) {
            return List.of();
        }
        AppConfig.Endpoint endpoint = config.endpoints.get(endpointName);
        int limit = Math.max(1, config.pagination.pageSize);
        return Pages.collect((cursor, index) -> {
            JsonNode root = fetch(endpointName, pageVars(vars, cursor, index));
            List<JsonNode> pageItems = JsonPath.readAll(root, endpoint.items);
            if (pageItems.size() == 1 && pageItems.getFirst().isArray()) {
                List<JsonNode> expanded = new ArrayList<>();
                pageItems.getFirst().forEach(expanded::add);
                pageItems = expanded;
            }
            String next = nextCursor(root, pageItems, index);
            boolean more = next != null && pageItems.size() >= Math.min(limit, Math.max(1, pageItems.size()))
                    && !"none".equalsIgnoreCase(config.pagination.style);
            if ("none".equalsIgnoreCase(config.pagination.style) || pageItems.isEmpty()) {
                return Page.last(pageItems);
            }
            if (next == null) {
                return Page.last(pageItems);
            }
            return Page.more(pageItems, next);
        }, Math.max(1, config.pagination.maxPages), Math.max(limit * Math.max(1, config.pagination.maxPages), limit));
    }

    private Map<String, String> pageVars(Map<String, String> vars, String cursor, int index) {
        Map<String, String> out = new LinkedHashMap<>(vars);
        String style = config.pagination.style == null ? "none" : config.pagination.style.toLowerCase(Locale.ROOT);
        switch (style) {
            case "page" -> out.put(config.pagination.pageParam, cursor == null
                    ? Integer.toString(config.pagination.startPage)
                    : cursor);
            case "offset" -> out.put(config.pagination.offsetParam, cursor == null ? "0" : cursor);
            case "cursor" -> {
                if (cursor != null) {
                    out.put(config.pagination.cursorParam, cursor);
                }
            }
            default -> {
            }
        }
        out.put(config.pagination.sizeParam, Integer.toString(config.pagination.pageSize));
        return out;
    }

    private String nextCursor(JsonNode root, List<JsonNode> pageItems, int index) {
        String style = config.pagination.style == null ? "none" : config.pagination.style.toLowerCase(Locale.ROOT);
        if ("none".equals(style) || pageItems.size() < config.pagination.pageSize) {
            return null;
        }
        return switch (style) {
            case "page" -> Integer.toString(config.pagination.startPage + index + 1);
            case "offset" -> Integer.toString((index + 1) * config.pagination.pageSize);
            case "cursor" -> {
                String next = AppConfig.notBlank(config.pagination.nextCursorPath)
                        ? JsonPath.text(root, config.pagination.nextCursorPath)
                        : "";
                yield next.isBlank() ? null : next;
            }
            default -> null;
        };
    }

    private JsonNode fetch(String endpointName, Map<String, String> vars) {
        AppConfig.Endpoint endpoint = config.endpoints.get(endpointName);
        if (endpoint == null) {
            return JsonPath.read(tools.jackson.databind.node.JsonNodeFactory.instance.objectNode(), "$");
        }
        limiter.acquire();
        String url = join(config.baseUrl, substitute(endpoint.path, vars));
        String query = substitute(endpoint.query, vars);
        String paging = pagingQuery(vars);
        String combined = joinQuery(query, paging);
        if (!combined.isBlank()) {
            url = url + (url.contains("?") ? "&" : "?") + combined;
        }
        String method = endpoint.method == null ? "GET" : endpoint.method.toUpperCase(Locale.ROOT);
        return http.exchange(method, url, headers(), null);
    }

    private String pagingQuery(Map<String, String> vars) {
        String style = config.pagination.style == null ? "none" : config.pagination.style.toLowerCase(Locale.ROOT);
        List<String> parts = new ArrayList<>();
        if ("page".equals(style) && vars.containsKey(config.pagination.pageParam)) {
            parts.add(JsonHttp.enc(config.pagination.pageParam) + "=" + JsonHttp.enc(vars.get(config.pagination.pageParam)));
        }
        if ("offset".equals(style) && vars.containsKey(config.pagination.offsetParam)) {
            parts.add(JsonHttp.enc(config.pagination.offsetParam) + "=" + JsonHttp.enc(vars.get(config.pagination.offsetParam)));
        }
        if ("cursor".equals(style) && vars.containsKey(config.pagination.cursorParam)) {
            parts.add(JsonHttp.enc(config.pagination.cursorParam) + "=" + JsonHttp.enc(vars.get(config.pagination.cursorParam)));
        }
        if (!"none".equals(style)) {
            parts.add(JsonHttp.enc(config.pagination.sizeParam) + "=" + JsonHttp.enc(Integer.toString(config.pagination.pageSize)));
        }
        return String.join("&", parts);
    }

    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        String type = config.authType == null ? "none" : config.authType.toLowerCase(Locale.ROOT);
        switch (type) {
            case "bearer" -> headers.put("Authorization", "Bearer " + config.token);
            case "basic" -> headers.put("Authorization", JsonHttp.basic(config.username, config.password));
            case "header" -> headers.put(config.headerName, config.token);
            default -> {
            }
        }
        return headers;
    }

    private String field(JsonNode node, String endpoint, String name) {
        AppConfig.Endpoint spec = config.endpoints.get(endpoint);
        if (spec == null) {
            return "";
        }
        String path = spec.fields.get(name);
        if (path == null || path.isBlank()) {
            return JsonPath.text(node, name);
        }
        return JsonPath.text(node, path);
    }

    private boolean has(String endpoint) {
        AppConfig.Endpoint spec = config.endpoints.get(endpoint);
        return spec != null && AppConfig.notBlank(spec.path);
    }

    private static String join(String base, String path) {
        if (path.startsWith("http://") || path.startsWith("https://")) {
            return path;
        }
        if (base.endsWith("/") && path.startsWith("/")) {
            return base.substring(0, base.length() - 1) + path;
        }
        if (!base.endsWith("/") && !path.startsWith("/")) {
            return base + "/" + path;
        }
        return base + path;
    }

    private static String substitute(String template, Map<String, String> vars) {
        if (template == null) {
            return "";
        }
        String out = template;
        for (Map.Entry<String, String> entry : vars.entrySet()) {
            out = out.replace("{" + entry.getKey() + "}", entry.getValue() == null ? "" : entry.getValue());
        }
        return out;
    }

    private static String joinQuery(String left, String right) {
        if (left == null || left.isBlank()) {
            return right == null ? "" : right;
        }
        if (right == null || right.isBlank()) {
            return left;
        }
        return left + "&" + right;
    }

    private static Instant instant(String value) {
        return ConnectorSupport.parseInstant(value);
    }

    private static int integer(String value) {
        try {
            return value == null || value.isBlank() ? 0 : (int) Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long longValue(String value) {
        try {
            return value == null || value.isBlank() ? 0L : (long) Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static double decimal(String value) {
        try {
            return value == null || value.isBlank() ? 0d : Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return 0d;
        }
    }

    private static boolean contains(String value, String query) {
        return value != null && query != null && value.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
    }
}
