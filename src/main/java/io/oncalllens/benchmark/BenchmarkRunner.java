package io.oncalllens.benchmark;

import io.oncalllens.analysis.RootCauseAnalyzer;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.json.Jsons;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.model.Models.CorrelationReport;
import tools.jackson.databind.JsonNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BenchmarkRunner {
    private BenchmarkRunner() {}

    public static Map<String, Object> run(Path casesFile, Path dataDir) throws Exception {
        JsonNode root = Jsons.parse(Files.readString(casesFile));
        AppConfig config = new AppConfig();
        config.dataDir = dataDir;
        config.kb.paths = List.of();
        config.kb.store = dataDir.resolve("bench-kb.sqlite").toString();
        List<Map<String, Object>> rows = new ArrayList<>();
        int named = 0;
        try (KnowledgeBase kb = new KnowledgeBase(config, null, new HashEmbeddingProvider(32))) {
            RootCauseAnalyzer analyzer = new RootCauseAnalyzer(kb);
            for (JsonNode item : root) {
                String id = Jsons.text(item, "id");
                String service = Jsons.text(item, "service");
                String title = Jsons.text(item, "title");
                String needle = Jsons.text(item, "needle");
                String expected = Jsons.text(item, "expected", Jsons.text(item, "cause", needle));
                CorrelationReport correlation = correlation(item, id, service, title);
                var ranked = analyzer.suggest(correlation, title);
                String top = ranked.hypotheses().isEmpty() ? "unknown" : ranked.hypotheses().getFirst().title();
                boolean unknown = "unknown".equalsIgnoreCase(top);
                // "cause" is scored strictly on the top title. "needle" alone also accepts the rationale.
                String cause = Jsons.text(item, "cause");
                boolean hit = !cause.isBlank() ? cause.equalsIgnoreCase(top) : "unknown".equalsIgnoreCase(needle) ? unknown
                        : top.toLowerCase().contains(needle.toLowerCase())
                        || (!ranked.hypotheses().isEmpty()
                        && ranked.hypotheses().getFirst().rationale().toLowerCase().contains(needle.toLowerCase()));
                if (hit) {
                    named++;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", id);
                row.put("title", title);
                row.put("expected", expected);
                row.put("needle", needle);
                row.put("oncallLens", top);
                row.put("namedCause", hit);
                row.put("unknown", unknown);
                row.put("holmesGpt", "pending");
                rows.add(row);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mode", "deterministic");
        out.put("cases", rows.size());
        out.put("named", named);
        out.put("holmesGpt", "pending");
        out.put("rows", rows);
        return out;
    }

    private static CorrelationReport correlation(JsonNode item, String id, String service, String title) {
        Instant start = Instant.parse("2026-12-01T00:00:00Z");
        Instant at = Instant.parse("2026-12-01T00:10:00Z");
        List<LogLine> logs = new ArrayList<>();
        String level = Jsons.text(item, "level", "error");
        String log = Jsons.text(item, "log");
        if (!log.isBlank()) {
            logs.add(new LogLine(at, service, level, log, "benchmark"));
        }
        for (JsonNode line : Jsons.array(item, "logs")) {
            logs.add(new LogLine(at, service, level, line.asString(""), "benchmark"));
        }
        List<ChangeEvent> changes = new ArrayList<>();
        String change = Jsons.text(item, "change");
        if (!change.isBlank()) {
            changes.add(new ChangeEvent(id + "-chg", "benchmark", service, "deploy", change, at.minusSeconds(120), "alex"));
        }
        List<Ticket> tickets = new ArrayList<>();
        String ticket = Jsons.text(item, "ticket");
        if (!ticket.isBlank()) {
            tickets.add(new Ticket(id + "-t", "benchmark", ticket, "open", service, "high", at, "", ticket));
        }
        List<ChatMessage> chat = new ArrayList<>();
        String message = Jsons.text(item, "chat");
        if (!message.isBlank()) {
            chat.add(new ChatMessage(at, "incidents", "alex", message));
        }
        return new CorrelationReport(
                service, start, Instant.parse("2026-12-01T01:00:00Z"),
                List.of(new Alert(id, "benchmark", title, service, "high", "triggered", at, "", Map.of())),
                List.of(), List.of(), logs, List.of(), changes, tickets, chat,
                List.of(), List.of(), title);
    }
}
