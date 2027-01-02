package io.oncalllens.tools;

import io.oncalllens.analysis.CorrelationService;
import io.oncalllens.analysis.RootCauseAnalyzer;
import io.oncalllens.change.ChangeModels.TraceDetail;
import io.oncalllens.change.ChangeModels.WhatChangedReport;
import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.change.WhatChangedService;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.metrics.MetricsSource;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.CmdbCi;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.model.Models.KbHit;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.MetricSnapshot;
import io.oncalllens.model.Models.RootCauseReport;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.json.Jsons;
import io.oncalllens.report.IncidentReport;
import io.oncalllens.report.IncidentReportAssembler;
import io.oncalllens.report.ReportRenderer;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.SecretRedactor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class OpsFacade {
    private final AppConfig config;
    private final ConnectorRegistry registry;
    private final KnowledgeBase knowledgeBase;
    private final MetricsRegistry metrics;
    private final CorrelationService correlation;
    private final RootCauseAnalyzer analyzer;
    private final IncidentReportAssembler reports;
    private final ReportRenderer renderer;
    private final ChangeRegistry changeRegistry;
    private final WhatChangedService whatChanged;
    private final PiiRedactor reportPii;
    private io.oncalllens.topology.TopologyService topology;
    private io.oncalllens.postmortem.PostmortemService postmortems;
    private io.oncalllens.console.ConsoleService console;
    private io.oncalllens.bot.IncidentBot bot;
    private io.oncalllens.memory.IncidentMemoryService memory;
    private io.oncalllens.investigate.InvestigationService investigations;
    private io.oncalllens.webhook.WebhookRuntime webhooks;

    public OpsFacade(AppConfig config, ConnectorRegistry registry, KnowledgeBase knowledgeBase) {
        this(config, registry, knowledgeBase, new MetricsRegistry(config, null, java.time.Clock.systemUTC()));
    }

    public OpsFacade(AppConfig config, ConnectorRegistry registry, KnowledgeBase knowledgeBase, MetricsRegistry metrics) {
        this(config, registry, knowledgeBase, metrics, new ChangeRegistry(config, null, java.time.Clock.systemUTC()));
    }

    public OpsFacade(AppConfig config, ConnectorRegistry registry, KnowledgeBase knowledgeBase, MetricsRegistry metrics,
                     ChangeRegistry changeRegistry) {
        this.config = config;
        this.registry = registry;
        this.knowledgeBase = knowledgeBase;
        this.metrics = metrics;
        this.changeRegistry = changeRegistry;
        this.correlation = new CorrelationService(registry, changeRegistry);
        this.analyzer = new RootCauseAnalyzer(knowledgeBase);
        this.reports = new IncidentReportAssembler(registry, metrics, analyzer, correlation::correlate);
        this.renderer = new ReportRenderer(config);
        this.whatChanged = new WhatChangedService(changeRegistry, registry);
        // Reports are shareable artifacts, so contact redaction stays on unless the operator turns PII off.
        this.reportPii = new PiiRedactor(config, new SecretRedactor(), true);
    }

    public void attachV050(io.oncalllens.topology.TopologyService topology,
                           io.oncalllens.memory.IncidentMemoryService memory,
                           io.oncalllens.investigate.InvestigationService investigations,
                           io.oncalllens.webhook.WebhookRuntime webhooks) {
        this.topology = topology;
        this.memory = memory;
        this.investigations = investigations;
        this.webhooks = webhooks;
        this.correlation.setTopology(topology);
        this.analyzer.setTopology(topology);
        this.analyzer.setMemory(memory);
        this.reports.setMemory(memory);
        this.reports.setTopology(topology);
    }

    public void attachV060(io.oncalllens.postmortem.PostmortemService postmortems,
                           io.oncalllens.console.ConsoleService console,
                           io.oncalllens.bot.IncidentBot bot) {
        this.postmortems = postmortems;
        this.console = console;
        this.bot = bot;
    }

    public Map<String, Object> generatePostmortem(String incidentId, String service, Integer windowMinutes, String format) {
        if (postmortems == null) {
            postmortems = new io.oncalllens.postmortem.PostmortemService(config, this);
        }
        return postmortems.generate(incidentId, service, windowMinutes, format);
    }

    public Map<String, Object> botFollowUp(String incidentId, String service, String question) {
        if (bot != null) {
            return bot.followUp(incidentId, service, question);
        }
        String resolved = service == null || service.isBlank() ? "checkout-api" : service;
        Map<String, Object> kb = kbSearch((question == null ? "" : question) + " " + resolved, 3);
        var causes = suggestRootCauses(resolved, incidentId, question, 90);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("incidentId", incidentId == null ? "" : incidentId);
        out.put("readOnly", true);
        out.put("question", question == null ? "" : question);
        out.put("kb", kb);
        out.put("hypotheses", causes.hypotheses());
        out.put("answer", causes.hypotheses().isEmpty() ? "unknown" : causes.hypotheses().getFirst().title());
        return out;
    }

    public Map<String, Object> notifyIncidentChannel(String incidentId, String service, String title, String status, String report) {
        requireWrites();
        if (bot == null) {
            throw new IllegalStateException("Incident bot is not configured");
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("incidentId", incidentId);
        params.put("service", service);
        params.put("title", title);
        params.put("status", status);
        params.put("report", report == null ? "" : report);
        return bot.post(params);
    }

    public Map<String, Object> investigateIncident(String incidentId, String service, String title) {
        if (investigations == null) {
            throw new IllegalStateException("Investigation service is not configured");
        }
        if ((incidentId == null || incidentId.isBlank()) && (service == null || service.isBlank())) {
            throw new IllegalArgumentException("Provide an incident id or a service name");
        }
        return investigations.investigate(incidentId, service, title);
    }

    public Map<String, Object> getServiceTopology(String service, String at) {
        if (topology == null) {
            return Map.of("service", service == null ? "" : service, "services", List.of(), "edges", List.of());
        }
        var principal = io.oncalllens.security.AuthContext.current();
        var graph = topology.snapshotFor(service, parseTime(at), principal.teamSet(),
                principal.admin() || principal.local());
        return Map.of("service", service == null ? "" : service, "at", graph.at().toString(),
                "services", graph.services(), "edges", graph.edges());
    }

    public Map<String, Object> getBlastRadius(String service, String at) {
        if (topology == null) {
            return Map.of("service", service == null ? "" : service, "dependents", List.of());
        }
        var principal = io.oncalllens.security.AuthContext.current();
        var visible = topology.snapshotFor(null, parseTime(at), principal.teamSet(),
                principal.admin() || principal.local());
        List<String> dependents = topology.blastRadius(service, parseTime(at)).stream()
                .filter(item -> visible.services().stream().anyMatch(item::equalsIgnoreCase)
                        || item.equalsIgnoreCase(service) && visible.services().stream().anyMatch(item::equalsIgnoreCase))
                .toList();
        if (!principal.admin() && !principal.local()
                && visible.services().stream().noneMatch(item -> item.equalsIgnoreCase(service))) {
            return Map.of("service", service == null ? "" : service, "dependents", List.of(),
                    "reason", "service not visible");
        }
        return Map.of("service", service == null ? "" : service, "dependents", dependents);
    }

    public Map<String, Object> getServiceDependencies(String service, String direction, String at) {
        boolean upstream = direction == null || direction.isBlank() || "upstream".equalsIgnoreCase(direction);
        List<String> items = topology == null ? List.of()
                : (upstream ? topology.upstream(service, parseTime(at)) : topology.downstream(service, parseTime(at)));
        return Map.of("service", service == null ? "" : service, "direction", upstream ? "upstream" : "downstream", "services", items);
    }

    public Map<String, Object> findSimilarIncidents(String service, String symptoms, String errorSignature,
                                                    String changeType, Integer limit) {
        return Map.of("matches", memory == null ? List.of()
                : memory.findSimilar(service, symptoms, errorSignature, changeType, limit));
    }

    public Map<String, Object> indexIncident(String incidentId, String service, String resolution) {
        if (memory == null) {
            return Map.of("ok", false, "reason", "incident memory is not configured");
        }
        return memory.index(incidentId, service, resolution, List.of());
    }

    public Map<String, Object> rateIncidentSuggestion(String incidentId, String suggestion, String rating) {
        if (memory == null) {
            return Map.of("ok", false, "reason", "incident memory is not configured");
        }
        return memory.feedback(incidentId, suggestion, rating);
    }

    public Map<String, Object> refreshTopology() {
        if (topology == null) {
            return Map.of("services", List.of(), "edges", 0);
        }
        var graph = topology.refresh(java.time.Instant.now());
        return Map.of("services", graph.services(), "edges", graph.edges().size(), "at", graph.at().toString());
    }

    public Map<String, Object> listConnectors() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("demo", config.demo);
        out.put("writesEnabled", config.writesEnabled);
        out.put("connectors", registry.statuses(config));
        out.put("plugins", registry.plugins());
        return out;
    }

    public Map<String, Object> listActiveAlerts(String service, String severity, Integer sinceMinutes, Integer limit) {
        Instant since = sinceMinutes == null ? Instant.now().minusSeconds(6 * 3600) : Instant.now().minusSeconds(sinceMinutes * 60L);
        int cap = limit == null || limit <= 0 ? 50 : Math.min(limit, 200);
        Queries.AlertQuery query = new Queries.AlertQuery(service, severity, since, Instant.now(), Math.max(cap, 500));
        List<Alert> alerts = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.ALERTS)) {
            try {
                alerts.addAll(connector.listAlerts(query));
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        List<Alert> deduped = io.oncalllens.connector.AlertDeduper.dedupe(alerts);
        List<Alert> flagged = io.oncalllens.connector.AlertPriority.flagged(deduped);
        List<Alert> active = io.oncalllens.connector.AlertPriority.active(deduped);
        int matched = active.size();
        if (active.size() > cap) {
            active = active.subList(0, cap);
        }
        Map<String, Object> out = result("alerts", active, errors);
        out.put("flaggedAlerts", flagged);
        out.put("matched", matched);
        out.put("truncated", matched > active.size());
        return out;
    }

    public Map<String, Object> getIncident(String id, String provider) {
        List<Incident> found = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        List<OpsConnector> connectors = provider == null || provider.isBlank()
                ? registry.all()
                : registry.find(provider).stream().toList();
        for (OpsConnector connector : connectors) {
            try {
                connector.getIncident(id).ifPresent(found::add);
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        if (found.isEmpty()) {
            return Map.of("found", false, "id", id, "errors", errors);
        }
        return Map.of("found", true, "incidents", found, "errors", errors);
    }

    public Map<String, Object> searchTickets(String query, String service, String status, Integer sinceMinutes) {
        Instant since = sinceMinutes == null ? null : Instant.now().minusSeconds(sinceMinutes * 60L);
        Queries.TicketQuery tq = new Queries.TicketQuery(query, service, status, since, 50);
        List<Ticket> tickets = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.TICKETS)) {
            try {
                tickets.addAll(connector.searchTickets(tq));
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        return result("tickets", tickets, errors);
    }

    public Map<String, Object> getRecentErrors(String service, Integer windowMinutes) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 60 : windowMinutes) * 60L);
        Queries.ErrorQuery query = new Queries.ErrorQuery(service, since, until, 50);
        List<ErrorIssue> errors = new ArrayList<>();
        List<LogLine> logs = new ArrayList<>();
        List<String> connectorErrors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.ERRORS)) {
            try {
                errors.addAll(connector.recentErrors(query));
            } catch (RuntimeException e) {
                connectorErrors.add(connector.id() + ": " + e.getMessage());
            }
        }
        for (OpsConnector connector : registry.with(Capability.LOGS)) {
            try {
                logs.addAll(connector.recentLogs(query));
            } catch (RuntimeException e) {
                connectorErrors.add(connector.id() + ": " + e.getMessage());
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("service", service);
        out.put("windowStart", since.toString());
        out.put("windowEnd", until.toString());
        out.put("errors", errors);
        out.put("logs", logs);
        out.put("connectorErrors", connectorErrors);
        return out;
    }

    public Map<String, Object> getMetricsSnapshot(String service, Integer windowMinutes) {
        return getMetricsSnapshot(service, windowMinutes, null);
    }

    public Map<String, Object> getMetricsSnapshot(String service, Integer windowMinutes, String source) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 60 : windowMinutes) * 60L);
        Queries.MetricQuery query = new Queries.MetricQuery(service, since, until);
        List<MetricSnapshot> snapshots = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        if (source == null || source.isBlank()) {
            for (OpsConnector connector : registry.with(Capability.METRICS)) {
                try {
                    connector.metricsSnapshot(query).ifPresent(snapshots::add);
                } catch (RuntimeException e) {
                    errors.add(connector.id() + ": " + e.getMessage());
                }
            }
        }
        Map<String, Object> out = result("snapshots", snapshots, errors);
        out.put("sources", queryMetricSources(source, service, since, until));
        return out;
    }

    public Map<String, Object> listMetricsSources() {
        return Map.of("demo", config.demo, "sources", metrics.statuses(config));
    }

    public Map<String, Object> queryMetrics(String source, String query, String kind, String time, String start,
                                            String end, String step) {
        List<Object> results = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (MetricsSource metricsSource : requireSources(source)) {
            try {
                if ("instant".equalsIgnoreCase(kind)) {
                    results.add(metricsSource.queryInstant(query, parseTime(time)));
                } else {
                    results.add(metricsSource.queryRange(query, parseTime(start), parseTime(end), step));
                }
            } catch (RuntimeException e) {
                errors.add(metricsSource.name() + ": " + e.getMessage());
            }
        }
        return result("results", results, errors);
    }

    public Map<String, Object> listMetricSeries(String source, String match, String start, String end) {
        List<Object> series = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (MetricsSource metricsSource : requireSources(source)) {
            try {
                series.add(Map.of("source", metricsSource.name(),
                        "series", metricsSource.listSeries(match, parseTime(start), parseTime(end))));
            } catch (RuntimeException e) {
                errors.add(metricsSource.name() + ": " + e.getMessage());
            }
        }
        return result("results", series, errors);
    }

    public Map<String, Object> listMetricLabels(String source, String match) {
        List<Object> labels = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (MetricsSource metricsSource : requireSources(source)) {
            try {
                labels.add(Map.of("source", metricsSource.name(), "labels", metricsSource.listLabels(match)));
            } catch (RuntimeException e) {
                errors.add(metricsSource.name() + ": " + e.getMessage());
            }
        }
        return result("results", labels, errors);
    }

    public Map<String, Object> detectMetricAnomalies(String source, String service, String query, String incidentAt,
                                                     Integer windowMinutes) {
        List<Object> reports = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Instant at = parseTime(incidentAt);
        for (MetricsSource metricsSource : requireSources(source)) {
            try {
                reports.add(metricsSource.detectAnomalies(service, query, at, windowMinutes == null ? 60 : windowMinutes));
            } catch (RuntimeException e) {
                errors.add(metricsSource.name() + ": " + e.getMessage());
            }
        }
        return result("reports", reports, errors);
    }

    public Map<String, Object> queryMetricLogs(String source, String query, String service, Integer windowMinutes,
                                               Integer limit) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 60 : windowMinutes) * 60L);
        List<Object> hits = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (MetricsSource metricsSource : requireSources(source)) {
            try {
                hits.add(Map.of("source", metricsSource.name(),
                        "hits", metricsSource.queryLogs(query, service, since, until, limit == null ? 50 : limit)));
            } catch (RuntimeException e) {
                errors.add(metricsSource.name() + ": " + e.getMessage());
            }
        }
        return result("results", hits, errors);
    }

    public Map<String, Object> generateIncidentReport(String incidentId, String service, Integer windowMinutes,
                                                      String channel, String format) {
        var report = reports.assemble(incidentId, service, windowMinutes, channel);
        var rendered = renderer.render(report, format);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("format", rendered.format());
        out.put("mediaType", rendered.mediaType());
        out.put("body", reportPii.redact(rendered.body()));
        out.put("report", redactReport(rendered.report()));
        return out;
    }

    private IncidentReport redactReport(IncidentReport report) {
        if (report == null || !reportPii.enabled()) {
            return report;
        }
        try {
            return Jsons.MAPPER.readValue(reportPii.redact(Jsons.pretty(report)), IncidentReport.class);
        } catch (RuntimeException e) {
            return report;
        }
    }

    public Map<String, Object> publishIncidentReport(String incidentId, String service, Integer windowMinutes,
                                                     String channel, String format, String destination, String target) {
        requireWrites();
        Map<String, Object> generated = generateIncidentReport(incidentId, service, windowMinutes, channel,
                format == null ? "markdown" : format);
        String body = String.valueOf(generated.get("body"));
        if (config.demo) {
            return Map.of("ok", true, "write", true, "demo", true, "destination", destination,
                    "target", target == null ? "" : target, "bytes", body.length());
        }
        String dest = destination == null ? "" : destination.toLowerCase();
        if (!dest.equals("confluence") && !dest.equals("jira") && !dest.equals("servicenow")) {
            throw new IllegalArgumentException("destination must be confluence, jira, or servicenow");
        }
        String title = "Incident report " + (incidentId == null || incidentId.isBlank() ? service : incidentId);
        OpsConnector publisher = requireConnector(dest);
        io.oncalllens.connector.plugin.WriteGate.call(() -> {
            publisher.publishReport(target, title, body);
            return null;
        });
        return Map.of("ok", true, "write", true, "destination", dest, "target", target == null ? "" : target);
    }

    public Map<String, Object> getChannelHistory(String channel, Integer sinceMinutes) {
        Instant since = Instant.now().minusSeconds((sinceMinutes == null ? 120 : sinceMinutes) * 60L);
        List<ChatMessage> messages = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.CHAT)) {
            try {
                messages.addAll(connector.channelHistory(channel, since, 50));
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        return result("messages", messages, errors);
    }

    public CorrelationReport correlateIncident(String service, Integer windowMinutes, String incidentId, String channel) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 90 : windowMinutes) * 60L);
        return correlation.correlate(service, since, until, incidentId, channel);
    }

    public Map<String, Object> lookupCmdb(String query) {
        List<CmdbCi> items = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (OpsConnector connector : registry.with(Capability.CMDB)) {
            try {
                items.addAll(connector.lookupCmdb(query));
            } catch (RuntimeException e) {
                errors.add(connector.id() + ": " + e.getMessage());
            }
        }
        return result("items", items, errors);
    }

    public Map<String, Object> kbSearch(String query, Integer limit) {
        int cap = limit == null || limit <= 0 ? 5 : Math.min(limit, 20);
        List<KbHit> hits = knowledgeBase.search(query, cap);
        return Map.of("query", query, "embeddingProvider", knowledgeBase.embeddings().name(), "hits", hits);
    }

    public Map<String, Object> kbIngest() {
        int chunks = knowledgeBase.ingest();
        return Map.of(
                "chunks", chunks,
                "embeddingProvider", knowledgeBase.embeddings().name(),
                "storeSize", knowledgeBase.size(),
                "connectorErrors", knowledgeBase.lastFetchErrors());
    }

    public RootCauseReport suggestRootCauses(String service, String incidentId, String context, Integer windowMinutes) {
        CorrelationReport report = correlateIncident(service, windowMinutes, incidentId, null);
        return analyzer.suggest(report, context);
    }

    public Map<String, Object> acknowledgeAlert(String provider, String alertId) {
        requireWrites();
        OpsConnector connector = requireConnector(provider);
        io.oncalllens.connector.plugin.WriteGate.call(() -> {
            connector.acknowledgeAlert(alertId);
            return null;
        });
        return Map.of("ok", true, "action", "acknowledge_alert", "provider", provider, "alertId", alertId, "write", true);
    }

    public Map<String, Object> addIncidentNote(String provider, String incidentId, String note) {
        requireWrites();
        OpsConnector connector = requireConnector(provider);
        io.oncalllens.connector.plugin.WriteGate.call(() -> {
            connector.addIncidentNote(incidentId, note);
            return null;
        });
        return Map.of("ok", true, "action", "add_incident_note", "provider", provider, "incidentId", incidentId, "write", true);
    }

    public Map<String, Object> commentOnTicket(String provider, String ticketId, String comment) {
        requireWrites();
        OpsConnector connector = requireConnector(provider);
        io.oncalllens.connector.plugin.WriteGate.call(() -> {
            connector.commentOnTicket(ticketId, comment);
            return null;
        });
        return Map.of("ok", true, "action", "comment_on_ticket", "provider", provider, "ticketId", ticketId, "write", true);
    }

    public Map<String, Object> listChangeSources() {
        return Map.of("demo", config.demo, "sources", changeRegistry.statuses());
    }

    public Map<String, Object> whatChanged(List<String> services, Integer windowMinutes, String start, String end) {
        Instant until = parseTime(end);
        Instant since = parseTime(start);
        if (until == null) {
            until = Instant.now();
        }
        if (since == null) {
            since = until.minusSeconds((windowMinutes == null ? 180 : windowMinutes) * 60L);
        }
        WhatChangedReport report = whatChanged.query(services, since, until);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("services", report.services());
        out.put("windowStart", report.windowStart().toString());
        out.put("windowEnd", report.windowEnd().toString());
        out.put("changes", report.changes());
        out.put("traces", report.traces());
        out.put("errors", report.errors());
        return out;
    }

    public Map<String, Object> searchTraces(String service, String query, Integer windowMinutes, Integer limit) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 60 : windowMinutes) * 60L);
        List<String> errors = new ArrayList<>();
        return result("traces", changeRegistry.traces(service, query, since, until, limit == null ? 20 : limit, errors), errors);
    }

    public Map<String, Object> getTrace(String traceId) {
        List<String> errors = new ArrayList<>();
        Optional<TraceDetail> found = changeRegistry.trace(traceId, errors);
        if (found.isEmpty()) {
            return Map.of("found", false, "traceId", traceId, "errors", errors);
        }
        return Map.of("found", true, "trace", found.get(), "errors", errors);
    }

    public Map<String, Object> executeWrite(String tool, Map<String, Object> params) {
        Map<String, Object> args = params == null ? Map.of() : params;
        return switch (tool) {
            case "acknowledge_alert" -> acknowledgeAlert(str(args, "provider"), str(args, "alertId"));
            case "add_incident_note" -> addIncidentNote(str(args, "provider"), str(args, "incidentId"), str(args, "note"));
            case "comment_on_ticket" -> commentOnTicket(str(args, "provider"), str(args, "ticketId"), str(args, "comment"));
            case "publish_incident_report" -> publishIncidentReport(str(args, "incidentId"), str(args, "service"),
                    integer(args, "windowMinutes"), str(args, "channel"), str(args, "format"),
                    str(args, "destination"), str(args, "target"));
            case "bot_post", "notify_incident_channel" -> bot == null ? Map.of("ok", false) : bot.post(args);
            case "save_report_to_kb" -> console == null ? Map.of("ok", false)
                    : console.saveToKb(str(args, "incidentId"), io.oncalllens.security.AuthContext.current());
            default -> throw new IllegalArgumentException("Unknown write tool: " + tool);
        };
    }

    public List<ChangeEvent> recentChanges(String service, Integer windowMinutes) {
        Instant until = Instant.now();
        Instant since = until.minusSeconds((windowMinutes == null ? 180 : windowMinutes) * 60L);
        List<ChangeEvent> changes = new ArrayList<>();
        Queries.ChangeQuery query = new Queries.ChangeQuery(service, since, until);
        for (OpsConnector connector : registry.with(Capability.CHANGES)) {
            changes.addAll(connector.recentChanges(query));
        }
        changeRegistry.changes(service, since, until, new ArrayList<>())
                .forEach(record -> changes.add(io.oncalllens.change.ChangeSupport.toEvent(record)));
        return changes;
    }

    private static String str(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static Integer integer(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n.intValue();
        }
        String s = String.valueOf(value);
        return s.isBlank() ? null : Integer.parseInt(s);
    }

    private void requireWrites() {
        if (!config.writesEnabled) {
            throw new IllegalStateException("Write tools are disabled. Set writesEnabled: true or ONCALL_LENS_WRITES_ENABLED=true.");
        }
    }

    private OpsConnector requireConnector(String provider) {
        Optional<OpsConnector> found = registry.find(provider);
        if (found.isEmpty()) {
            throw new IllegalArgumentException("Unknown or disabled provider: " + provider);
        }
        return found.get();
    }

    private List<Object> queryMetricSources(String source, String service, Instant since, Instant until) {
        List<Object> results = new ArrayList<>();
        for (MetricsSource metricsSource : metrics.select(source)) {
            try {
                String query = service == null ? "up" : "avg(rate(http_requests_total{service=\"" + service + "\"}[5m]))";
                if (!metricsSource.type().matches("prometheus|promql|thanos|mimir|cortex|victoriametrics|victoria-metrics|demo")) {
                    query = service;
                }
                results.add(metricsSource.queryRange(query, since, until, "60s"));
            } catch (RuntimeException e) {
                results.add(Map.of("source", metricsSource.name(), "error", e.getMessage()));
            }
        }
        return results;
    }

    private List<MetricsSource> requireSources(String source) {
        List<MetricsSource> selected = metrics.select(source);
        if (selected.isEmpty()) {
            throw new IllegalArgumentException("Unknown or disabled metrics source: " + source);
        }
        return selected;
    }

    private static Instant parseTime(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        Instant parsed = io.oncalllens.connector.ConnectorSupport.parseInstant(value);
        if (parsed == null) {
            throw new IllegalArgumentException("Unrecognised timestamp: " + value);
        }
        return parsed;
    }

    private static Map<String, Object> result(String key, Object value, List<String> errors) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(key, value);
        out.put("connectorErrors", errors);
        return out;
    }
}
