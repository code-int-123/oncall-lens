package io.oncalllens.console;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.model.KbDocument;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.postmortem.PostmortemService;
import io.oncalllens.security.ApprovalService;
import io.oncalllens.security.AuditLog;
import io.oncalllens.security.AuthContext;
import io.oncalllens.security.Principal;
import io.oncalllens.tools.OpsFacade;
import io.oncalllens.webhook.WebhookInbox;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ConsoleService {
    private final AppConfig config;
    private final WebhookInbox inbox;
    private final ReviewStore reviews;
    private final OpsFacade facade;
    private final PostmortemService postmortems;
    private final KnowledgeBase knowledgeBase;
    private final AuditLog audit;
    private final ApprovalService approvals;

    public ConsoleService(AppConfig config, WebhookInbox inbox, ReviewStore reviews, OpsFacade facade,
                          PostmortemService postmortems, KnowledgeBase knowledgeBase, AuditLog audit) {
        this(config, inbox, reviews, facade, postmortems, knowledgeBase, audit, null);
    }

    public ConsoleService(AppConfig config, WebhookInbox inbox, ReviewStore reviews, OpsFacade facade,
                          PostmortemService postmortems, KnowledgeBase knowledgeBase, AuditLog audit,
                          ApprovalService approvals) {
        this.config = config;
        this.inbox = inbox;
        this.reviews = reviews;
        this.facade = facade;
        this.postmortems = postmortems;
        this.knowledgeBase = knowledgeBase;
        this.audit = audit;
        this.approvals = approvals;
    }

    public List<Map<String, Object>> list(Principal principal) {
        List<Map<String, Object>> out = new ArrayList<>();
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        for (Map<String, Object> row : inbox.listInvestigations()) {
            if (visible(String.valueOf(row.get("service")), principal)) {
                Map<String, Object> copy = new LinkedHashMap<>(row);
                copy.put("kind", "investigation");
                out.add(copy);
                seen.add(String.valueOf(row.get("incidentId")));
            }
        }
        if (config.demo && visible("checkout-api", principal) && seen.add("INC-4821")) {
            Map<String, Object> demo = new LinkedHashMap<>();
            demo.put("kind", "incident");
            demo.put("incidentId", "INC-4821");
            demo.put("service", "checkout-api");
            demo.put("status", "triggered");
            demo.put("mode", "demo");
            out.add(demo);
        }
        @SuppressWarnings("unchecked")
        List<io.oncalllens.connector.api.model.Alert> alerts =
                (List<io.oncalllens.connector.api.model.Alert>) facade.listActiveAlerts(null, null, 360, 50).get("alerts");
        if (alerts != null) {
            for (var alert : alerts) {
                if (!visible(alert.service(), principal)) {
                    continue;
                }
                Map<String, Object> incident = new LinkedHashMap<>();
                incident.put("kind", "incident");
                incident.put("incidentId", alert.id());
                incident.put("service", alert.service());
                incident.put("status", alert.status());
                incident.put("title", alert.title());
                incident.put("mode", alert.provider());
                out.add(incident);
            }
        }
        record(principal, "console_list", Map.of(), "ok");
        return out;
    }

    public Map<String, Object> detail(String incidentId, Principal principal) {
        String json = inbox.investigationJson(incidentId);
        String service = serviceFor(incidentId, json);
        requireVisible(service, principal);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("investigation", json);
        out.put("service", service);
        reviews.get(incidentId).ifPresent(review -> out.put("review", review));
        record(principal, "console_detail", Map.of("incidentId", incidentId), "ok");
        return out;
    }

    public String serviceFor(String incidentId) {
        return serviceFor(incidentId, inbox.investigationJson(incidentId));
    }

    public Map<String, Object> edit(String incidentId, String service, String body, Principal principal) {
        String resolved = service;
        if (resolved == null || resolved.isBlank()) {
            resolved = serviceFor(incidentId);
        }
        requireVisible(resolved, principal);
        String teams = teamFor(resolved);
        reviews.save(incidentId, resolved, body == null ? "" : body, "draft", teams);
        record(principal, "console_edit", Map.of("incidentId", incidentId), "ok");
        return reviews.get(incidentId).orElseThrow();
    }

    public Map<String, Object> approve(String incidentId, Principal principal) {
        Map<String, Object> review = reviews.get(incidentId)
                .orElseThrow(() -> new IllegalArgumentException("No draft report for " + incidentId));
        requireVisible(String.valueOf(review.get("service")), principal);
        reviews.save(incidentId, String.valueOf(review.get("service")), String.valueOf(review.get("body")),
                "approved", String.valueOf(review.get("teams")));
        record(principal, "console_approve", Map.of("incidentId", incidentId), "ok");
        return reviews.get(incidentId).orElseThrow();
    }

    public Map<String, Object> requestSave(String incidentId, Principal principal) {
        if (approvals != null && approvals.required()) {
            Map<String, Object> review = reviews.get(incidentId)
                    .orElseThrow(() -> new IllegalArgumentException("No report for " + incidentId));
            requireVisible(String.valueOf(review.get("service")), principal);
            return approvals.preview("save_report_to_kb", Map.of("incidentId", incidentId), principal);
        }
        return saveToKb(incidentId, principal);
    }

    public Map<String, Object> saveToKb(String incidentId, Principal principal) {
        if (!config.writesEnabled) {
            throw new IllegalStateException("writes are disabled");
        }
        Map<String, Object> review = reviews.get(incidentId)
                .orElseThrow(() -> new IllegalArgumentException("No report for " + incidentId));
        if (!"approved".equals(review.get("status"))) {
            throw new IllegalStateException("Approve the report before saving it to the knowledge base");
        }
        String service = String.valueOf(review.get("service"));
        requireVisible(service, principal);
        String teams = String.valueOf(review.getOrDefault("teams", ""));
        List<String> allowed = teams.isBlank() ? List.of() : List.of(teams.split(","));
        knowledgeBase.indexDocument(new KbDocument("postmortem-" + incidentId, "console",
                "Postmortem " + incidentId, "postmortems/" + incidentId, String.valueOf(review.get("body")), allowed));
        record(principal, "console_save_kb", Map.of("incidentId", incidentId), "ok");
        return Map.of("ok", true, "incidentId", incidentId, "indexed", true, "teams", allowed);
    }

    public Map<String, Object> postmortem(String incidentId, String service, Principal principal) {
        String resolved = service;
        if (resolved == null || resolved.isBlank()) {
            resolved = serviceFor(incidentId);
        }
        if (resolved == null || resolved.isBlank()) {
            resolved = "checkout-api";
        }
        requireVisible(resolved, principal);
        Map<String, Object> generated = postmortems.generate(incidentId, resolved, 90, null);
        if (reviews.get(incidentId).isEmpty()
                || "draft".equals(String.valueOf(reviews.get(incidentId).orElseThrow().get("status")))) {
            reviews.save(incidentId, resolved, String.valueOf(generated.get("body")), "draft", teamFor(resolved));
        }
        generated = new LinkedHashMap<>(generated);
        generated.put("review", reviews.get(incidentId).orElse(Map.of()));
        record(principal, "console_postmortem", Map.of("incidentId", incidentId), "ok");
        return generated;
    }

    public Map<String, Object> seedDraft(String incidentId, String service, Principal principal) {
        String resolved = service;
        if (resolved == null || resolved.isBlank()) {
            resolved = serviceFor(incidentId);
        }
        if (resolved == null || resolved.isBlank()) {
            resolved = "checkout-api";
        }
        requireVisible(resolved, principal);
        if (reviews.get(incidentId).isEmpty()) {
            Map<String, Object> report = facade.generateIncidentReport(incidentId, resolved, 90, null, "markdown");
            reviews.save(incidentId, resolved, String.valueOf(report.get("body")), "draft", teamFor(resolved));
        }
        return reviews.get(incidentId).orElseThrow();
    }

    private String serviceFor(String incidentId, String investigationJson) {
        String fromReview = reviews.get(incidentId).map(row -> String.valueOf(row.get("service"))).orElse("");
        if (fromReview != null && !fromReview.isBlank() && !"null".equals(fromReview)) {
            return fromReview;
        }
        String marker = "\"service\":\"";
        int start = investigationJson == null ? -1 : investigationJson.indexOf(marker);
        if (start >= 0) {
            int from = start + marker.length();
            int end = investigationJson.indexOf('"', from);
            if (end > from) {
                return investigationJson.substring(from, end);
            }
        }
        for (Map<String, Object> row : inbox.listInvestigations()) {
            if (incidentId.equals(String.valueOf(row.get("incidentId")))) {
                return String.valueOf(row.get("service"));
            }
        }
        return "";
    }

    private boolean visible(String service, Principal principal) {
        if (principal == null || principal.local() || principal.admin() || principal.teams().isEmpty()) {
            return true;
        }
        String team = teamFor(service);
        return team.isBlank() || principal.teams().contains(team);
    }

    private void requireVisible(String service, Principal principal) {
        if (!visible(service, principal)) {
            throw new SecurityException("This incident is not visible to the current team");
        }
    }

    private String teamFor(String service) {
        if (service == null) {
            return "";
        }
        return config.webhooks.serviceTeams.getOrDefault(service, "");
    }

    private void record(Principal principal, String action, Map<String, Object> params, String status) {
        if (audit != null) {
            audit.record(principal == null ? AuthContext.current() : principal, action, params, status, "");
        }
    }
}
