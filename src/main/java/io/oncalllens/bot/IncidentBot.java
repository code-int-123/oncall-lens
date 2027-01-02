package io.oncalllens.bot;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.ConnectorException;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.security.ApprovalService;
import io.oncalllens.security.AuditLog;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.Principal;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.tools.OpsFacade;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class IncidentBot {
    private final AppConfig config;
    private final JsonHttp http;
    private final OpsFacade facade;
    private final ApprovalService approvals;
    private final AuditLog audit;
    private final PiiRedactor pii;

    public IncidentBot(AppConfig config, JsonHttp http, OpsFacade facade, ApprovalService approvals, AuditLog audit) {
        this.config = config;
        this.http = http;
        this.facade = facade;
        this.approvals = approvals;
        this.audit = audit;
        this.pii = new PiiRedactor(config, new SecretRedactor(), true);
    }

    public Map<String, Object> onIncident(String incidentId, String service, String title, String status, String report) {
        if (!config.bot.enabled) {
            return Map.of("ok", true, "skipped", "bot disabled");
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("incidentId", incidentId);
        params.put("service", service);
        params.put("title", title);
        params.put("status", status);
        params.put("report", report == null ? "" : report);
        if (!config.writesEnabled) {
            audit(incidentId, "bot_post", "writes disabled");
            return Map.of("ok", true, "posted", false, "reason", "writes disabled");
        }
        if (approvals != null && approvals.required()) {
            Map<String, Object> preview = approvals.preview("bot_post", params, Principal.anonymousHttp());
            audit(incidentId, "bot_post", "pending");
            return preview;
        }
        return post(params);
    }

    public Map<String, Object> post(Map<String, Object> params) {
        String incidentId = String.valueOf(params.getOrDefault("incidentId", "unknown"));
        String text = pii.redact("Incident " + incidentId + " " + params.getOrDefault("status", "updated")
                + "\n" + params.getOrDefault("title", "")
                + "\n" + params.getOrDefault("report", ""));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("incidentId", incidentId);
        List<String> errors = new ArrayList<>();
        if (slackEnabled()) {
            deliver(out, errors, "slack", () -> slackPost(incidentId, text));
        }
        if (teamsEnabled()) {
            deliver(out, errors, "teams", () -> teamsPost(incidentId, text));
        }
        out.put("posted", out.containsKey("slack") || out.containsKey("teams"));
        if (!errors.isEmpty()) {
            out.put("error", String.join("; ", errors));
        }
        audit(incidentId, "bot_post", errors.isEmpty() ? "posted" : "error");
        return out;
    }

    public Map<String, Object> followUp(String incidentId, String service, String question) {
        String q = question == null ? "" : question;
        String resolved = service == null || service.isBlank() ? "checkout-api" : service;
        Map<String, Object> kb = facade.kbSearch(q + " " + resolved, 3);
        var causes = facade.suggestRootCauses(resolved, incidentId, q, 90);
        var correlation = facade.correlateIncident(resolved, 90, incidentId, null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("incidentId", incidentId);
        out.put("readOnly", true);
        out.put("question", q);
        out.put("kb", kb);
        out.put("hypotheses", causes.hypotheses());
        out.put("correlation", correlation.summary());
        out.put("tools", List.of("kb_search", "suggest_root_causes", "correlate_incident"));
        out.put("answer", pii.redact(causes.hypotheses().isEmpty() ? "unknown" : causes.hypotheses().getFirst().title()));
        audit(incidentId, "bot_followup", "ok");
        return out;
    }

    public Map<String, Object> reply(String incidentId, String channel, String thread, String text) {
        if (!config.bot.enabled) {
            return Map.of("ok", true, "posted", false, "reason", "bot disabled");
        }
        if (!config.writesEnabled) {
            audit(incidentId, "bot_reply", "writes disabled");
            return Map.of("ok", true, "posted", false, "reason", "writes disabled");
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("incidentId", incidentId);
        params.put("channel", channel == null ? "" : channel);
        params.put("thread", thread == null ? "" : thread);
        params.put("report", text == null ? "" : text);
        params.put("status", "follow-up");
        if (approvals != null && approvals.required()) {
            Map<String, Object> preview = approvals.preview("bot_post", params, Principal.anonymousHttp());
            audit(incidentId, "bot_reply", "pending");
            return preview;
        }
        return postReply(params);
    }

    private Map<String, Object> postReply(Map<String, Object> params) {
        String incidentId = String.valueOf(params.getOrDefault("incidentId", "unknown"));
        String text = pii.redact(String.valueOf(params.getOrDefault("report", "")));
        String channel = String.valueOf(params.getOrDefault("channel", ""));
        String thread = String.valueOf(params.getOrDefault("thread", ""));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("incidentId", incidentId);
        List<String> errors = new ArrayList<>();
        if (slackEnabled()) {
            deliver(out, errors, "slack", () -> slackReply(incidentId, channel, thread, text));
        }
        if (teamsEnabled()) {
            deliver(out, errors, "teams", () -> teamsReply(incidentId, channel, text));
        }
        out.put("posted", out.containsKey("slack") || out.containsKey("teams"));
        if (!errors.isEmpty()) {
            out.put("error", String.join("; ", errors));
        }
        audit(incidentId, "bot_reply", errors.isEmpty() ? "posted" : "error");
        return out;
    }

    /** One destination failing must not stop the other. */
    private static void deliver(Map<String, Object> out, List<String> errors, String destination,
                                Supplier<Map<String, Object>> send) {
        try {
            out.put(destination, send.get());
        } catch (RuntimeException e) {
            errors.add(destination + ": " + e.getMessage());
        }
    }

    /** Slack reports most failures as HTTP 200 with {@code ok:false}. */
    private JsonNode slackMessage(String base, Map<String, Object> body) {
        JsonNode posted = http.post(base + "/api/chat.postMessage", bearer(), body);
        if (!posted.path("ok").asBoolean(true)) {
            throw new ConnectorException("Slack chat.postMessage failed: " + posted.path("error").asString("unknown"));
        }
        return posted;
    }

    private Map<String, Object> slackPost(String incidentId, String text) {
        String base = trim(slackBase());
        String channel = channelName(incidentId);
        if (config.bot.createChannels) {
            try {
                http.post(base + "/api/conversations.create", bearer(), Map.of("name", channel));
            } catch (RuntimeException ignored) {
                // Reuse the channel when it already exists.
            }
        }
        JsonNode posted = slackMessage(base, Map.of("channel", channel, "text", text));
        return Map.of("channel", channel, "ok", posted.path("ok").asBoolean(true), "ts", Jsons.text(posted, "ts"));
    }

    private Map<String, Object> slackReply(String incidentId, String channel, String thread, String text) {
        String base = trim(slackBase());
        String target = channel == null || channel.isBlank() ? channelName(incidentId) : channel;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("channel", target);
        body.put("text", text);
        if (thread != null && !thread.isBlank()) {
            body.put("thread_ts", thread);
        }
        JsonNode posted = slackMessage(base, body);
        return Map.of("channel", target, "ok", posted.path("ok").asBoolean(true), "ts", Jsons.text(posted, "ts"));
    }

    private Map<String, Object> teamsReply(String incidentId, String channel, String text) {
        String base = trim(config.bot.teamsApiBase);
        String target = channel == null || channel.isBlank() ? channelName(incidentId) : channel;
        http.post(base + "/teams/" + config.bot.teamsTeamId + "/channels/" + target + "/messages",
                Map.of("Content-Type", "application/json"), Map.of("text", text));
        return Map.of("channel", target, "ok", true);
    }

    private Map<String, Object> teamsPost(String incidentId, String text) {
        String base = trim(config.bot.teamsApiBase);
        String channel = channelName(incidentId);
        if (config.bot.createChannels) {
            try {
                http.post(base + "/teams/" + config.bot.teamsTeamId + "/channels", Map.of("Content-Type", "application/json"),
                        Map.of("displayName", channel));
            } catch (RuntimeException ignored) {
                // Reuse the channel when it already exists.
            }
        }
        http.post(base + "/teams/" + config.bot.teamsTeamId + "/channels/" + channel + "/messages",
                Map.of("Content-Type", "application/json"), Map.of("text", text));
        return Map.of("channel", channel, "ok", true);
    }

    private boolean slackEnabled() {
        return config.slack.enabled() || AppConfig.notBlank(config.bot.slackApiBase);
    }

    private boolean teamsEnabled() {
        return AppConfig.notBlank(config.bot.teamsApiBase);
    }

    private String slackBase() {
        return AppConfig.notBlank(config.bot.slackApiBase) ? config.bot.slackApiBase : config.slack.apiBase;
    }

    private Map<String, String> bearer() {
        String token = AppConfig.notBlank(config.slack.botToken) ? config.slack.botToken : "bot";
        return Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json");
    }

    private void audit(String incidentId, String action, String detail) {
        if (audit != null) {
            audit.record(Principal.anonymousHttp(), action, Map.of("incidentId", incidentId == null ? "" : incidentId), "ok", detail);
        }
    }

    private static String channelName(String incidentId) {
        String raw = incidentId == null ? "unknown" : incidentId.toLowerCase().replaceAll("[^a-z0-9-]", "-");
        return "inc-" + raw;
    }

    private static String trim(String base) {
        if (base == null) {
            return "";
        }
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }
}
