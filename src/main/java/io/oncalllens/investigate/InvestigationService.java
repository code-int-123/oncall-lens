package io.oncalllens.investigate;

import io.oncalllens.config.AppConfig;
import io.oncalllens.json.Jsons;
import io.oncalllens.llm.LlmMessage;
import io.oncalllens.llm.LlmProvider;
import io.oncalllens.llm.LlmReply;
import io.oncalllens.memory.IncidentMemoryService;
import io.oncalllens.model.Models.Hypothesis;
import io.oncalllens.model.Models.RootCauseReport;
import io.oncalllens.security.AuditLog;
import io.oncalllens.security.AuthContext;
import io.oncalllens.security.Principal;
import io.oncalllens.tools.OpsFacade;
import io.oncalllens.topology.TopologyService;
import io.oncalllens.webhook.WebhookInbox;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class InvestigationService {
    private final AppConfig config;
    private final OpsFacade facade;
    private final LlmProvider llm;
    private final TopologyService topology;
    private final IncidentMemoryService memory;
    private final WebhookInbox inbox;
    private final AuditLog audit;

    public InvestigationService(AppConfig config, OpsFacade facade, LlmProvider llm, TopologyService topology,
                                IncidentMemoryService memory, WebhookInbox inbox, AuditLog audit) {
        this.config = config;
        this.facade = facade;
        this.llm = llm;
        this.topology = topology;
        this.memory = memory;
        this.inbox = inbox;
        this.audit = audit;
    }

    public Map<String, Object> investigate(String incidentId, String service, String title) {
        return investigate(incidentId, service, title, true);
    }

    public Map<String, Object> investigate(String incidentId, String service, String title, boolean persist) {
        List<Map<String, Object>> trail = new ArrayList<>();
        String resolvedService = service == null || service.isBlank() ? "checkout-api" : service;
        step(trail, "start", Map.of("incidentId", n(incidentId), "service", resolvedService));
        if (!visible(resolvedService)) {
            Map<String, Object> denied = new LinkedHashMap<>();
            denied.put("incidentId", n(incidentId));
            denied.put("service", resolvedService);
            denied.put("mode", "denied");
            denied.put("hypotheses", List.of());
            denied.put("reason", "service not visible");
            denied.put("audit", trail);
            denied.put("posting", Map.of("posted", List.of(), "reason", "acl"));
            step(trail, "acl", Map.of("visible", false));
            return denied;
        }

        if (topology != null) {
            topology.refresh(null);
            step(trail, "topology", topology.snapshot(resolvedService, null));
        }
        Map<String, Object> metrics = safe(() -> facade.getMetricsSnapshot(resolvedService, 60, null));
        step(trail, "metrics", metrics);
        Map<String, Object> logs = safe(() -> facade.getRecentErrors(resolvedService, 60));
        step(trail, "logs", logs);
        Map<String, Object> changes = safe(() -> facade.whatChanged(List.of(resolvedService), 180, null, null));
        step(trail, "changes", changes);
        Map<String, Object> traces = safe(() -> facade.searchTraces(resolvedService, null, 60, 10));
        step(trail, "traces", traces);
        List<Map<String, Object>> similar = memory == null ? List.of()
                : memory.findSimilar(resolvedService, title, title, null, 5);
        step(trail, "similar", similar);
        Map<String, Object> kb = safe(() -> facade.kbSearch((title == null ? "" : title) + " " + resolvedService, 5));
        step(trail, "kb", kb);

        RootCauseReport deterministic = facade.suggestRootCauses(resolvedService, incidentId, title, 90);
        step(trail, "deterministic", Map.of("hypotheses", deterministic.hypotheses().size()));

        String mode = "deterministic";
        boolean partial = false;
        List<Map<String, Object>> hypotheses = fromDeterministic(deterministic);
        Set<String> knownEvidence = knownEvidence(trail, deterministic);
        if (llm != null && llm.configured()) {
            try {
                Reasoned reasoned = reason(incidentId, resolvedService, title, trail, knownEvidence, metrics, logs,
                        changes, traces, similar, kb);
                if (reasoned.partial()) {
                    partial = true;
                    mode = "partial";
                    if (!reasoned.hypotheses().isEmpty()) {
                        hypotheses = reasoned.hypotheses();
                    }
                } else if (!reasoned.hypotheses().isEmpty()) {
                    hypotheses = reasoned.hypotheses();
                    mode = "llm";
                }
            } catch (RuntimeException e) {
                step(trail, "llm_fallback", Map.of("error", String.valueOf(e.getMessage())));
                mode = "fallback";
            }
        }

        Map<String, Object> report = facade.generateIncidentReport(incidentId, resolvedService, 90, null, "markdown");
        step(trail, "report", Map.of("format", report.get("format")));
        Map<String, Object> posting = postResults(incidentId, resolvedService, String.valueOf(report.get("body")));
        step(trail, "post", posting);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("incidentId", n(incidentId));
        out.put("service", resolvedService);
        out.put("mode", mode);
        out.put("partial", partial);
        if (partial) {
            out.put("partialReason", "Investigation budget exhausted; findings so far are partial.");
        }
        out.put("llm", llm == null ? "none" : llm.name());
        out.put("hypotheses", hypotheses);
        out.put("similarPastIncidents", similar);
        out.put("report", report);
        out.put("audit", trail);
        out.put("posting", posting);
        out.put("disclaimer", "Hypotheses are ranked leads, not confirmed causes. Writes stay behind the writes flag.");
        if (persist && inbox != null) {
            inbox.saveInvestigation(n(incidentId) + "-inv", n(incidentId), resolvedService,
                    partial ? "partial" : "complete", mode,
                    Jsons.stringify(report), Jsons.stringify(trail));
        }
        if (audit != null) {
            audit.record(AuthContext.current(), "investigate_incident",
                    Map.of("incidentId", n(incidentId), "service", resolvedService), "ok", mode);
        }
        return out;
    }

    private Reasoned reason(String incidentId, String service, String title,
                            List<Map<String, Object>> trail, Set<String> knownEvidence, Object... evidence) {
        InvestigationBudget budget = new InvestigationBudget(config.llm.maxToolCalls, config.llm.maxTokens, config.llm.maxMillis);
        List<LlmMessage> messages = new ArrayList<>();
        messages.add(LlmMessage.system(PromptGuard.systemPrompt()));
        StringBuilder user = new StringBuilder();
        user.append("Investigate incident ").append(n(incidentId)).append(" on ").append(service).append('\n');
        user.append(PromptGuard.wrap("title", n(title))).append('\n');
        for (Object item : evidence) {
            user.append(PromptGuard.wrap("evidence", Jsons.stringify(item))).append('\n');
        }
        messages.add(LlmMessage.user(user.toString()));
        int remainingTokens = config.llm.maxTokens;
        List<Map<String, Object>> accepted = new ArrayList<>();
        while (!budget.exhausted()) {
            LlmReply reply;
            try {
                reply = llm.complete(messages, Math.min(800, remainingTokens));
            } catch (RuntimeException e) {
                step(trail, "llm_error", Map.of("error", String.valueOf(e.getMessage())));
                throw e;
            }
            if (reply == null || reply.text() == null || reply.text().isBlank()) {
                step(trail, "llm_error", Map.of("error", "empty or refused reply"));
                throw new IllegalStateException("LLM returned an empty or refused reply");
            }
            budget.addTokens(reply.totalTokens());
            remainingTokens = Math.max(16, remainingTokens - reply.totalTokens());
            step(trail, "llm", Map.of("tokens", reply.totalTokens(), "text", clip(reply.text())));
            JsonNode node = parseJson(reply.text());
            if (node != null && node.has("hypotheses")) {
                List<Map<String, Object>> parsed = hypothesesFrom(node, knownEvidence, trail);
                if (!parsed.isEmpty()) {
                    return new Reasoned(parsed, false);
                }
                messages.add(LlmMessage.assistant(reply.text()));
                messages.add(LlmMessage.user("Those hypotheses cited unknown evidence. Use only evidence ids already collected."));
                budget.addToolCall();
                continue;
            }
            if (node != null && node.has("tool")) {
                String tool = Jsons.text(node, "tool");
                if (PromptGuard.isWrite(tool) || !PromptGuard.allowedRead(tool)) {
                    step(trail, "rejected_tool", Map.of("tool", tool));
                    messages.add(LlmMessage.assistant(reply.text()));
                    messages.add(LlmMessage.user("That tool is not allowed. Use a read-only tool or return hypotheses."));
                    budget.addToolCall();
                    continue;
                }
                budget.addToolCall();
                Object result = callRead(tool, node.path("args"));
                step(trail, "tool", Map.of("tool", tool));
                knownEvidence.addAll(tokens(Jsons.stringify(result)));
                messages.add(LlmMessage.assistant(reply.text()));
                messages.add(LlmMessage.user(PromptGuard.wrap(tool, Jsons.stringify(result))));
                continue;
            }
            messages.add(LlmMessage.assistant(reply.text()));
            messages.add(LlmMessage.user("Reply with JSON hypotheses or a read-only tool request."));
            budget.addToolCall();
        }
        step(trail, "budget", Map.of("toolCalls", budget.toolCalls(), "tokens", budget.tokens(), "partial", true));
        return new Reasoned(accepted, true);
    }

    private Object callRead(String tool, JsonNode args) {
        String service = Jsons.text(args, "service", "checkout-api");
        return switch (tool) {
            case "correlate_incident" -> facade.correlateIncident(service, 90, Jsons.text(args, "incidentId"), null);
            case "get_metrics_snapshot" -> facade.getMetricsSnapshot(service, 60, null);
            case "get_recent_errors" -> facade.getRecentErrors(service, 60);
            case "what_changed" -> facade.whatChanged(List.of(service), 180, null, null);
            case "search_traces" -> facade.searchTraces(service, null, 60, 10);
            case "get_trace" -> facade.getTrace(Jsons.text(args, "traceId"));
            case "kb_search" -> facade.kbSearch(Jsons.text(args, "query", service), 5);
            case "find_similar_incidents" -> memory == null ? List.of()
                    : memory.findSimilar(service, Jsons.text(args, "symptoms"), Jsons.text(args, "errorSignature"),
                    Jsons.text(args, "changeType"), 5);
            case "get_service_topology" -> topology == null ? Map.of() : topology.snapshot(service, null);
            case "get_blast_radius" -> topology == null ? List.of() : topology.blastRadius(service, null);
            case "suggest_root_causes" -> facade.suggestRootCauses(service, Jsons.text(args, "incidentId"), null, 90);
            case "generate_incident_report" -> facade.generateIncidentReport(Jsons.text(args, "incidentId"), service, 90, null, "json");
            default -> Map.of("error", "unsupported");
        };
    }

    private Map<String, Object> postResults(String incidentId, String service, String body) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("writesEnabled", config.writesEnabled);
        List<String> posted = new ArrayList<>();
        List<String> pending = new ArrayList<>();
        if (!config.writesEnabled) {
            out.put("posted", posted);
            out.put("pendingApproval", pending);
            out.put("reason", "writes disabled");
            return out;
        }
        AppConfig.AutoPost auto = config.webhooks.autoPost;
        if (auto.slack) {
            if (claim(incidentId, "slack")) {
                facade.addIncidentNote("demo", n(incidentId), body);
                posted.add("slack");
            }
        } else {
            pending.add("slack");
        }
        if (auto.ticket) {
            if (claim(incidentId, "ticket")) {
                if (AppConfig.notBlank(auto.ticketId)) {
                    facade.commentOnTicket(auto.ticketProvider, auto.ticketId, body);
                }
                posted.add("ticket");
            }
        } else {
            pending.add("ticket");
        }
        if (auto.confluence) {
            if (claim(incidentId, "confluence")) {
                facade.publishIncidentReport(incidentId, service, 90, null, "markdown", "confluence",
                        AppConfig.notBlank(auto.confluenceTarget) ? auto.confluenceTarget : "INCIDENTS");
                posted.add("confluence");
            }
        } else {
            pending.add("confluence");
        }
        out.put("posted", posted);
        out.put("pendingApproval", pending);
        return out;
    }

    private static List<Map<String, Object>> fromDeterministic(RootCauseReport report) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Hypothesis hypothesis : report.hypotheses()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("rank", hypothesis.rank());
            row.put("title", hypothesis.title());
            row.put("confidence", hypothesis.confidence());
            row.put("rationale", hypothesis.rationale());
            row.put("evidence", hypothesis.evidence());
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> hypothesesFrom(JsonNode node, Set<String> knownEvidence,
                                                     List<Map<String, Object>> trail) {
        List<Map<String, Object>> out = new ArrayList<>();
        int rank = 1;
        for (JsonNode item : node.path("hypotheses")) {
            List<String> evidence = new ArrayList<>();
            boolean hallucinated = false;
            for (JsonNode value : item.path("evidence")) {
                String id = value.asString("");
                evidence.add(id);
                if (looksLikeId(id) && !known(knownEvidence, id)) {
                    hallucinated = true;
                }
            }
            if (hallucinated) {
                step(trail, "rejected_evidence", Map.of("title", Jsons.text(item, "title", "unknown")));
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("rank", rank++);
            row.put("title", Jsons.text(item, "title", "unknown"));
            double confidence = item.path("confidence").asDouble(0.4);
            row.put("confidence", Math.min(0.95, Math.max(0, confidence)));
            row.put("rationale", Jsons.text(item, "rationale"));
            row.put("evidence", evidence);
            out.add(row);
        }
        return out;
    }

    private boolean visible(String service) {
        Map<String, String> teams = config.webhooks.serviceTeams;
        if (teams == null || teams.isEmpty() || service == null) {
            return true;
        }
        String team = teams.get(service);
        if (team == null || team.isBlank()) {
            return true;
        }
        Principal principal = AuthContext.current();
        return principal.canAccess(List.of(team));
    }

    private boolean claim(String incidentId, String destination) {
        if (inbox == null) {
            return true;
        }
        return inbox.claimPost(n(incidentId) + "-" + destination, n(incidentId), destination);
    }

    private static Set<String> knownEvidence(List<Map<String, Object>> trail, RootCauseReport report) {
        Set<String> known = new LinkedHashSet<>();
        known.addAll(tokens(Jsons.stringify(trail)));
        if (report != null) {
            known.addAll(tokens(Jsons.stringify(report)));
            for (Hypothesis hypothesis : report.hypotheses()) {
                hypothesis.evidence().forEach(item -> {
                    known.add(n(item.ref()).toLowerCase(Locale.ROOT));
                    known.add(n(item.summary()).toLowerCase(Locale.ROOT));
                });
            }
        }
        return known;
    }

    private static boolean looksLikeId(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return trimmed.matches("[A-Za-z]{1,8}-?\\d{2,}") || trimmed.matches("[a-f0-9-]{8,}");
    }

    private static boolean known(Set<String> knownEvidence, String id) {
        String needle = id.toLowerCase(Locale.ROOT);
        if (knownEvidence.contains(needle)) {
            return true;
        }
        for (String item : knownEvidence) {
            if (item.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> tokens(String text) {
        Set<String> out = new LinkedHashSet<>();
        if (text == null) {
            return out;
        }
        for (String token : text.toLowerCase(Locale.ROOT).split("[^a-z0-9._:-]+")) {
            if (token.length() >= 3) {
                out.add(token);
            }
        }
        return out;
    }

    private record Reasoned(List<Map<String, Object>> hypotheses, boolean partial) {}

    private static JsonNode parseJson(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        try {
            return Jsons.parse(trimmed.substring(start, end + 1));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void step(List<Map<String, Object>> trail, String name, Object detail) {
        trail.add(Map.of("step", name, "detail", detail == null ? "" : detail));
    }

    private static Map<String, Object> safe(java.util.function.Supplier<Map<String, Object>> call) {
        try {
            return call.get();
        } catch (RuntimeException e) {
            return Map.of("error", String.valueOf(e.getMessage()));
        }
    }

    private static String n(String value) {
        return value == null ? "" : value;
    }

    private static String clip(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 400 ? text : text.substring(0, 400);
    }
}
