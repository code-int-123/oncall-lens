package io.oncalllens.postmortem;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.report.MustacheRenderer;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.tools.OpsFacade;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class PostmortemService {
    private final AppConfig config;
    private final OpsFacade facade;
    private final PiiRedactor pii;
    private final MustacheRenderer mustache = new MustacheRenderer();
    private io.oncalllens.webhook.WebhookInbox inbox;

    public PostmortemService(AppConfig config, OpsFacade facade) {
        this.config = config;
        this.facade = facade;
        this.pii = new PiiRedactor(config, new SecretRedactor(), true);
    }

    public void setInbox(io.oncalllens.webhook.WebhookInbox inbox) {
        this.inbox = inbox;
    }

    public Map<String, Object> generate(String incidentId, String service, Integer windowMinutes, String format) {
        CorrelationReport correlation = facade.correlateIncident(service, windowMinutes, incidentId, null);
        List<Map<String, String>> timeline = timeline(correlation);
        List<String> known = new ArrayList<>();
        List<String> unknowns = new ArrayList<>();
        if (correlation.alerts().isEmpty()) {
            unknowns.add("No alert was available for this window.");
        } else {
            known.add(correlation.alerts().size() + " alert(s) overlapped the window.");
        }
        if (correlation.changes().isEmpty()) {
            unknowns.add("No deploy or config change was found.");
        } else {
            known.add("A change landed in the window: " + correlation.changes().getFirst().summary());
        }
        if (correlation.tickets().isEmpty()) {
            unknowns.add("No ticket was linked.");
        }
        if (correlation.chat().isEmpty()) {
            unknowns.add("No incident-channel messages were available.");
        }
        String cause = "unknown";
        try {
            var ranked = facade.suggestRootCauses(correlation.service(), incidentId, correlation.summary(), windowMinutes);
            if (!ranked.hypotheses().isEmpty()) {
                cause = ranked.hypotheses().getFirst().title();
            }
        } catch (RuntimeException e) {
            unknowns.add("Root-cause ranking failed: " + e.getMessage());
        }
        if (cause == null || cause.isBlank() || "unknown".equalsIgnoreCase(cause)) {
            unknowns.add("The suspected cause is unknown.");
            cause = "unknown";
        }
        Map<String, Object> model = new LinkedHashMap<>();
        model.put("title", correlation.summary() == null || correlation.summary().isBlank() ? "unknown" : correlation.summary());
        model.put("incidentId", blank(incidentId));
        model.put("service", blank(correlation.service()));
        model.put("status", correlation.incidents().isEmpty() ? "unknown" : blank(correlation.incidents().getFirst().status()));
        model.put("windowStart", String.valueOf(correlation.windowStart()));
        model.put("windowEnd", String.valueOf(correlation.windowEnd()));
        model.put("summary", blank(correlation.summary()));
        model.put("timeline", timeline);
        model.put("known", known);
        model.put("unknowns", unknowns);
        model.put("cause", cause);
        model.put("actions", actions(incidentId, correlation));
        model.put("followUps", List.of("Confirm each timeline item on the live system", "Record the verified cause"));
        String template = loadTemplate(format);
        String body = pii.redact(mustache.render(template, model));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("incidentId", blank(incidentId));
        out.put("service", blank(correlation.service()));
        out.put("format", format == null || format.isBlank() ? config.postmortem.defaultTemplate : format);
        out.put("body", body);
        out.put("timeline", timeline);
        out.put("unknowns", unknowns);
        out.put("cause", cause);
        return out;
    }

    static List<Map<String, String>> timeline(CorrelationReport correlation) {
        List<Map<String, String>> items = new ArrayList<>();
        for (Alert alert : correlation.alerts()) {
            items.add(item(alert.startedAt(), "alert", alert.title(), alert.provider(), alert.id()));
        }
        for (ChangeEvent change : correlation.changes()) {
            items.add(item(change.at(), "change", change.summary(), change.provider(), change.id()));
        }
        for (Ticket ticket : correlation.tickets()) {
            items.add(item(ticket.updatedAt(), "ticket", ticket.title(), ticket.provider(), ticket.id()));
        }
        for (ChatMessage message : correlation.chat()) {
            items.add(item(message.at(), "chat", message.text(), "chat", message.channel()));
        }
        if (correlation.traces() != null) {
            correlation.traces().forEach(trace -> items.add(item(trace.startedAt(), "trace",
                    trace.name() == null ? trace.traceId() : trace.name(), trace.provider(), trace.traceId())));
        }
        // Instant.toString() drops trailing zeros, so text order is wrong within one second.
        items.sort(Comparator.comparing(row -> "unknown".equals(row.get("at")) ? Instant.MAX : Instant.parse(row.get("at"))));
        return items;
    }

    private List<String> actions(String incidentId, CorrelationReport correlation) {
        List<String> actions = new ArrayList<>();
        if (inbox != null && incidentId != null && !incidentId.isBlank()) {
            String json = inbox.investigationJson(incidentId);
            if (json.contains("\"found\":true")) {
                actions.add("Investigation recorded for " + incidentId);
            }
        }
        if (!correlation.incidents().isEmpty() && correlation.incidents().getFirst().notes() != null) {
            correlation.incidents().getFirst().notes().forEach(note -> {
                if (note != null && !note.isBlank()) {
                    actions.add(note);
                }
            });
        }
        return actions;
    }

    private static Map<String, String> item(Instant at, String kind, String summary, String source, String ref) {
        Map<String, String> row = new LinkedHashMap<>();
        row.put("at", at == null ? "unknown" : at.toString());
        row.put("kind", kind);
        row.put("summary", summary == null || summary.isBlank() ? "unknown" : summary);
        row.put("source", source == null ? "unknown" : source);
        row.put("ref", ref == null ? "unknown" : ref);
        return row;
    }

    private String loadTemplate(String format) {
        String name = format == null || format.isBlank() || "markdown".equals(format) || "md".equals(format)
                ? config.postmortem.defaultTemplate : format;
        if (name.contains("..") || name.contains("/") || name.contains("\\")) {
            throw new IllegalArgumentException("Template name must be a file name");
        }
        if (AppConfig.notBlank(config.postmortem.templatesDir)) {
            Path custom = Path.of(config.postmortem.templatesDir).resolve(name);
            if (Files.isRegularFile(custom)) {
                try {
                    return Files.readString(custom);
                } catch (Exception e) {
                    throw new IllegalStateException("Unable to read postmortem template", e);
                }
            }
        }
        try (InputStream in = PostmortemService.class.getResourceAsStream("/reports/" + name)) {
            if (in == null) {
                throw new IllegalArgumentException("Unknown postmortem template: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Unable to load postmortem template", e);
        }
    }

    private static String blank(String value) {
        return value == null || value.isBlank() ? "unknown" : value;
    }
}
