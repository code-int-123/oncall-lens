package io.oncalllens.report;

import io.oncalllens.analysis.RootCauseAnalyzer;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.metrics.MetricsModels.Anomaly;
import io.oncalllens.metrics.MetricsModels.AnomalyReport;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.metrics.MetricsSource;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.model.Models.CorrelationReport;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.model.Models.Evidence;
import io.oncalllens.model.Models.Hypothesis;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.model.Models.KbHit;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.model.Models.RootCauseReport;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.api.model.TimelineEvent;
import io.oncalllens.connector.api.model.TraceEvent;
import io.oncalllens.report.IncidentReport.EvidenceLink;
import io.oncalllens.report.IncidentReport.KbMatch;
import io.oncalllens.report.IncidentReport.SuspectedCause;
import io.oncalllens.report.IncidentReport.TimelineItem;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class IncidentReportAssembler {
    static final String UNKNOWN = "unknown";

    private final ConnectorRegistry registry;
    private final MetricsRegistry metrics;
    private final RootCauseAnalyzer analyzer;
    private final CorrelationFn correlate;
    private io.oncalllens.memory.IncidentMemoryService memory;
    private io.oncalllens.topology.TopologyService topology;

    public IncidentReportAssembler(ConnectorRegistry registry, MetricsRegistry metrics, RootCauseAnalyzer analyzer,
                                   CorrelationFn correlate) {
        this.registry = registry;
        this.metrics = metrics;
        this.analyzer = analyzer;
        this.correlate = correlate;
    }

    public void setMemory(io.oncalllens.memory.IncidentMemoryService memory) {
        this.memory = memory;
    }

    public void setTopology(io.oncalllens.topology.TopologyService topology) {
        this.topology = topology;
    }

    public IncidentReport assemble(String incidentId, String service, Integer windowMinutes, String channel) {
        Incident incident = findIncident(incidentId);
        String resolvedService = firstKnown(service, incident == null ? null : incident.service());
        if (UNKNOWN.equals(resolvedService) && incident == null && (incidentId == null || incidentId.isBlank())) {
            throw new IllegalArgumentException("Provide an incident id or a service name");
        }
        int window = windowMinutes == null || windowMinutes <= 0 ? 90 : windowMinutes;
        Instant until = Instant.now();
        Instant since = until.minusSeconds(window * 60L);
        if (incident != null && incident.startedAt() != null && incident.startedAt().isBefore(since)) {
            since = incident.startedAt().minusSeconds(30 * 60L);
        }
        String correlateService = UNKNOWN.equals(resolvedService) ? null : resolvedService;
        CorrelationReport correlation = correlate.correlate(correlateService, since, until, incidentId, channel);
        RootCauseReport causes = analyzer.suggest(correlation, incident == null ? null : incident.title());
        List<String> missing = new ArrayList<>(correlation.connectorErrors() == null ? List.of() : correlation.connectorErrors());
        List<AnomalyReport> anomalies = detectAnomalies(correlateService, incident, window, missing);
        List<TimelineItem> timeline = mergeTimeline(incident, correlation, anomalies);
        boolean timelineTruncated = timeline.stream().anyMatch(item -> "summary".equals(item.kind())
                && item.summary() != null && item.summary().startsWith("Timeline truncated"));
        Hypothesis top = causes.hypotheses().isEmpty() ? null : causes.hypotheses().getFirst();

        String title = incident != null && notBlank(incident.title())
                ? incident.title()
                : firstKnown(correlation.summary(), "Incident report");
        String severity = incident != null && notBlank(incident.severity())
                ? incident.severity()
                : firstAlertSeverity(correlation.alerts());
        String status = incident != null && notBlank(incident.status()) ? incident.status() : UNKNOWN;
        String started = instant(incident == null ? firstAlertTime(correlation.alerts()) : incident.startedAt());
        String detected = instant(firstAlertTime(correlation.alerts()));
        String resolved = resolvedAt(incident, status);
        String impact = impact(correlation);
        List<String> actions = actionsTaken(incident, correlation);
        List<String> followUps = followUps(top);
        List<String> questions = new ArrayList<>(openQuestions(incidentId, incident, severity, impact, resolved, correlation, anomalies));
        if (timelineTruncated) {
            questions.add("Timeline was truncated; later events are summarised rather than listed.");
        }
        if (status != null && status.toLowerCase(Locale.ROOT).contains("reopen")) {
            questions.add("Incident was resolved and later reopened.");
        }
        for (KbHit hit : causes.relatedKnowledge()) {
            String blob = ((hit.title() == null ? "" : hit.title()) + " " + (hit.excerpt() == null ? "" : hit.excerpt()))
                    .toLowerCase(Locale.ROOT);
            if (blob.contains("prior occurrence") || blob.contains("prior ") || blob.contains("recurring")
                    || blob.contains("last quarter") || blob.contains("same pool exhaustion")) {
                questions.add("Prior occurrence: " + hit.title() + " (" + hit.path() + ")");
                break;
            }
        }

        return new IncidentReport(
                firstKnown(incidentId, incident == null ? null : incident.id()),
                resolvedService,
                title,
                firstKnown(correlation.summary(), title),
                severity,
                impact,
                status,
                started,
                detected,
                resolved,
                correlation.windowStart().toString(),
                correlation.windowEnd().toString(),
                timeline,
                suspected(top, causes.disclaimer()),
                kbMatches(causes.relatedKnowledge()),
                similarPast(resolvedService, title),
                actions,
                followUps,
                questions,
                sources(correlation, anomalies, missing),
                "This report is assembled from connected sources. Missing fields are marked unknown. "
                        + "Suspected causes are hypotheses, not confirmed findings."
        );
    }

    private List<IncidentReport.SimilarIncident> similarPast(String service, String title) {
        if (memory == null) {
            return List.of();
        }
        List<IncidentReport.SimilarIncident> out = new ArrayList<>();
        for (java.util.Map<String, Object> row : memory.similarForReport(service, title)) {
            out.add(new IncidentReport.SimilarIncident(
                    String.valueOf(row.getOrDefault("incidentId", "")),
                    String.valueOf(row.getOrDefault("title", "")),
                    String.valueOf(row.getOrDefault("service", "")),
                    String.valueOf(row.getOrDefault("whatFixedIt", "")),
                    String.valueOf(row.getOrDefault("score", ""))));
        }
        return out;
    }

    private Incident findIncident(String incidentId) {
        if (incidentId == null || incidentId.isBlank()) {
            return null;
        }
        for (OpsConnector connector : registry.all()) {
            try {
                var found = connector.getIncident(incidentId);
                if (found.isPresent()) {
                    return found.get();
                }
            } catch (RuntimeException ignored) {
                // a missing incident on one provider should not fail the report
            }
        }
        return null;
    }

    private List<AnomalyReport> detectAnomalies(String service, Incident incident, int window, List<String> missing) {
        List<AnomalyReport> reports = new ArrayList<>();
        Instant at = incident != null && incident.startedAt() != null ? incident.startedAt() : Instant.now();
        for (MetricsSource source : metrics.all()) {
            try {
                reports.add(source.detectAnomalies(service, null, at, window));
            } catch (RuntimeException e) {
                missing.add(source.name() + ": " + e.getMessage());
            }
        }
        return reports;
    }

    private List<TimelineItem> mergeTimeline(Incident incident, CorrelationReport correlation, List<AnomalyReport> anomalies) {
        List<TimedItem> items = new ArrayList<>();
        if (incident != null) {
            for (TimelineEvent event : incident.timeline()) {
                items.add(timed(event.at(), event.kind(), event.summary(), incident.provider(), incident.id()));
            }
            for (String note : incident.notes()) {
                items.add(timed(null, "note", note, incident.provider(), incident.id()));
            }
        }
        for (Alert alert : correlation.alerts()) {
            items.add(timed(alert.startedAt(), "alert", alert.title(), alert.provider(), alert.id()));
            if (alert.status() != null && alert.status().toLowerCase(Locale.ROOT).contains("ack")) {
                items.add(timed(null, "ack", "Alert acknowledged: " + alert.title(), alert.provider(), alert.id()));
            }
        }
        for (ErrorIssue error : correlation.errors()) {
            items.add(timed(error.lastSeen(), "error", error.title(), error.provider(), error.id()));
        }
        for (LogLine log : correlation.logs()) {
            items.add(timed(log.at(), "log", log.message(), log.provider(), log.service()));
        }
        for (ChangeEvent change : correlation.changes()) {
            items.add(timed(change.at(), "change", change.summary(), change.provider(), change.id()));
        }
        if (correlation.traces() != null) {
            for (TraceEvent trace : correlation.traces()) {
                items.add(timed(trace.startedAt(), "trace",
                        trace.name() + " " + trace.durationMs() + "ms" + (trace.error() ? " error" : ""),
                        trace.provider(), trace.traceId()));
            }
        }
        for (Ticket ticket : correlation.tickets()) {
            items.add(timed(ticket.updatedAt(), "ticket", ticket.title(), ticket.provider(), ticket.id()));
        }
        for (ChatMessage chat : correlation.chat()) {
            items.add(timed(chat.at(), "chat", chat.user() + ": " + chat.text(), "chat", chat.channel()));
        }
        for (AnomalyReport report : anomalies) {
            for (Anomaly anomaly : report.anomalies()) {
                items.add(timed(anomaly.at(), "metric_anomaly",
                        anomaly.series() + " value " + anomaly.value() + " vs baseline " + anomaly.baseline(),
                        report.source(), anomaly.series()));
            }
        }
        // Instant.toString() drops trailing zeros, so "....00Z" sorts after "....00.5Z".
        // Sort the instants, then render a fixed-width timestamp.
        items.sort(Comparator.comparing(TimedItem::at, Comparator.nullsLast(Instant::compareTo))
                .thenComparing(item -> item.item().kind(), Comparator.nullsLast(String::compareTo))
                .thenComparing(item -> item.item().source(), Comparator.nullsLast(String::compareTo))
                .thenComparing(item -> item.item().ref(), Comparator.nullsLast(String::compareTo)));
        List<TimelineItem> ordered = new ArrayList<>(items.size());
        for (TimedItem item : items) {
            ordered.add(item.item());
        }
        if (ordered.size() > TIMELINE_LIMIT) {
            List<TimelineItem> kept = new ArrayList<>();
            List<TimelineItem> rest = new ArrayList<>();
            for (TimelineItem item : ordered) {
                if (kept.size() < TIMELINE_LIMIT && important(item)) {
                    kept.add(item);
                } else {
                    rest.add(item);
                }
            }
            for (TimelineItem item : rest) {
                if (kept.size() >= TIMELINE_LIMIT) {
                    break;
                }
                kept.add(item);
            }
            kept.sort(Comparator.comparing(TimelineItem::at, Comparator.nullsLast(String::compareTo)));
            int omitted = ordered.size() - kept.size();
            kept.add(new TimelineItem(instant(null), "summary",
                    "Timeline truncated to " + TIMELINE_LIMIT + " events; " + omitted + " later events omitted",
                    "report", "timeline"));
            return kept;
        }
        return ordered;
    }

    static final int TIMELINE_LIMIT = 500;

    private static boolean important(TimelineItem item) {
        String summary = item.summary() == null ? "" : item.summary().toLowerCase(Locale.ROOT);
        return "alert".equals(item.kind()) && (summary.contains("critical") || summary.contains("sev1")
                || summary.contains("p1") || summary.contains("real incident"));
    }

    private static TimedItem timed(Instant at, String kind, String summary, String source, String ref) {
        return new TimedItem(at, new TimelineItem(instant(at), blankToUnknown(kind), blankToUnknown(summary),
                blankToUnknown(source), blankToUnknown(ref)));
    }

    private record TimedItem(Instant at, TimelineItem item) {}

    private static SuspectedCause suspected(Hypothesis top, String disclaimer) {
        if (top == null || top.title() == null || top.title().isBlank() || UNKNOWN.equalsIgnoreCase(top.title())
                || top.confidence() <= 0.0) {
            return new SuspectedCause(UNKNOWN, "0.0",
                    top == null || top.rationale() == null ? "The cause is unknown from the connected sources." : top.rationale(),
                    List.of(), disclaimer);
        }
        List<EvidenceLink> evidence = new ArrayList<>();
        for (Evidence item : top.evidence()) {
            evidence.add(new EvidenceLink(blankToUnknown(item.kind()), blankToUnknown(item.provider()),
                    blankToUnknown(item.summary()), blankToUnknown(item.ref())));
        }
        for (KbHit hit : top.citations()) {
            evidence.add(new EvidenceLink("kb", blankToUnknown(hit.source()), blankToUnknown(hit.title()),
                    blankToUnknown(hit.path())));
        }
        return new SuspectedCause(blankToUnknown(top.title()), String.valueOf(top.confidence()),
                blankToUnknown(top.rationale()), evidence, disclaimer);
    }

    private static List<KbMatch> kbMatches(List<KbHit> hits) {
        List<KbMatch> matches = new ArrayList<>();
        for (KbHit hit : hits) {
            matches.add(new KbMatch(blankToUnknown(hit.title()), blankToUnknown(hit.source()),
                    blankToUnknown(hit.path()), blankToUnknown(hit.excerpt()), String.valueOf(hit.score())));
        }
        return matches;
    }

    private static List<String> actionsTaken(Incident incident, CorrelationReport correlation) {
        Set<String> actions = new LinkedHashSet<>();
        if (incident != null) {
            for (String note : incident.notes()) {
                if (looksLikeAction(note)) {
                    actions.add(note);
                }
            }
            if (incident.status() != null && incident.status().toLowerCase(Locale.ROOT).contains("ack")) {
                actions.add("Incident status is " + incident.status());
            }
            for (TimelineEvent event : incident.timeline()) {
                if (looksLikeAction(event.summary())) {
                    actions.add(event.summary());
                }
            }
        }
        for (ChatMessage chat : correlation.chat()) {
            if (looksLikeAction(chat.text())) {
                actions.add(chat.user() + ": " + chat.text());
            }
        }
        return actions.isEmpty() ? List.of(UNKNOWN) : List.copyOf(actions);
    }

    private static List<String> followUps(Hypothesis top) {
        if (top == null || top.nextChecks() == null || top.nextChecks().isEmpty()) {
            return List.of(UNKNOWN);
        }
        return top.nextChecks();
    }

    private static List<String> openQuestions(String incidentId, Incident incident, String severity, String impact,
                                              String resolved, CorrelationReport correlation, List<AnomalyReport> anomalies) {
        List<String> questions = new ArrayList<>();
        if (UNKNOWN.equals(resolved)) {
            questions.add("Resolution time is unknown from the connected sources.");
        }
        if (UNKNOWN.equals(impact)) {
            questions.add("Customer or business impact is unknown from the connected sources.");
        }
        if (incident == null && incidentId != null && !incidentId.isBlank()) {
            questions.add("No incident record was found for the supplied id.");
        }
        if (correlation.changes().isEmpty()) {
            questions.add("No deploy or change events were found in the window.");
        }
        boolean anyAnomaly = anomalies.stream().anyMatch(report -> !report.anomalies().isEmpty());
        if (!anyAnomaly) {
            questions.add("No metric anomaly was confirmed in the configured metrics sources.");
        }
        if (UNKNOWN.equals(severity)) {
            questions.add("Severity is unknown.");
        }
        if (correlation.connectorErrors() != null) {
            for (String error : correlation.connectorErrors()) {
                questions.add("Missing source: " + error);
            }
        }
        return questions.isEmpty() ? List.of(UNKNOWN) : questions;
    }

    private String impact(CorrelationReport correlation) {
        java.util.LinkedHashSet<String> services = new java.util.LinkedHashSet<>();
        for (Alert alert : correlation.alerts()) {
            if (alert.service() != null && !alert.service().isBlank()) {
                services.add(alert.service());
            }
        }
        if (topology != null && correlation.service() != null) {
            try {
                services.addAll(topology.blastRadius(correlation.service(), correlation.windowEnd()));
            } catch (RuntimeException ignored) {
                // Topology is optional for the report.
            }
        }
        String blast = services.isEmpty() ? "" : " Blast radius: " + String.join(", ", services) + ".";
        if (correlation.tickets().isEmpty()) {
            return blast.isBlank() ? UNKNOWN : blast.trim();
        }
        Ticket first = correlation.tickets().getFirst();
        String detail = firstKnown(first.snippet(), first.title());
        if (UNKNOWN.equals(detail)) {
            return correlation.tickets().size() + " related ticket(s) were found. Customer impact text is unknown." + blast;
        }
        return correlation.tickets().size() + " related ticket(s). " + detail + blast;
    }

    private static String resolvedAt(Incident incident, String status) {
        if (incident == null || status == null) {
            return UNKNOWN;
        }
        String lower = status.toLowerCase(Locale.ROOT);
        if (lower.contains("resolv") || lower.contains("closed")) {
            return incident.timeline().isEmpty() ? UNKNOWN : instant(incident.timeline().getLast().at());
        }
        return UNKNOWN;
    }

    private static String firstAlertSeverity(List<Alert> alerts) {
        return alerts.isEmpty() || !notBlank(alerts.getFirst().severity()) ? UNKNOWN : alerts.getFirst().severity();
    }

    private static Instant firstAlertTime(List<Alert> alerts) {
        return alerts.stream().map(Alert::startedAt).filter(at -> at != null).min(Instant::compareTo).orElse(null);
    }

    private static List<String> sources(CorrelationReport correlation, List<AnomalyReport> anomalies, List<String> missing) {
        Set<String> sources = new LinkedHashSet<>();
        correlation.alerts().forEach(item -> sources.add(item.provider()));
        correlation.incidents().forEach(item -> sources.add(item.provider()));
        correlation.errors().forEach(item -> sources.add(item.provider()));
        correlation.changes().forEach(item -> sources.add(item.provider()));
        if (correlation.traces() != null) {
            correlation.traces().forEach(item -> sources.add(item.provider()));
        }
        correlation.tickets().forEach(item -> sources.add(item.provider()));
        anomalies.forEach(item -> sources.add(item.source()));
        if (!correlation.chat().isEmpty()) {
            sources.add("chat");
        }
        if (missing != null) {
            for (String error : missing) {
                if (error != null && !error.isBlank()) {
                    sources.add("missing:" + error);
                }
            }
        }
        return sources.isEmpty() ? List.of(UNKNOWN) : List.copyOf(sources);
    }

    private static boolean looksLikeAction(String text) {
        if (!notBlank(text)) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("roll") || lower.contains("restart") || lower.contains("mitigat")
                || lower.contains("paged") || lower.contains("ack") || lower.contains("fail over")
                || lower.contains("failover") || lower.contains("scaled") || lower.contains("disabled");
    }

    private static String instant(Instant at) {
        if (at == null) {
            return UNKNOWN;
        }
        return java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss")
                .withZone(java.time.ZoneOffset.UTC)
                .format(at) + String.format(".%09dZ", at.getNano());
    }

    private static String firstKnown(String... values) {
        for (String value : values) {
            if (notBlank(value)) {
                return value;
            }
        }
        return UNKNOWN;
    }

    private static String blankToUnknown(String value) {
        return notBlank(value) ? value : UNKNOWN;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    @FunctionalInterface
    public interface CorrelationFn {
        CorrelationReport correlate(String service, Instant since, Instant until, String incidentId, String channel);
    }
}
