package io.oncalllens.model;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class Models {
    private Models() {}

    public record Alert(
            String id,
            String provider,
            String title,
            String service,
            String severity,
            String status,
            Instant startedAt,
            String url,
            Map<String, String> labels
    ) {}

    public record TimelineEvent(Instant at, String kind, String summary, String actor) {}

    public record Incident(
            String id,
            String provider,
            String title,
            String service,
            String severity,
            String status,
            Instant startedAt,
            List<String> responders,
            List<String> notes,
            List<TimelineEvent> timeline,
            String url
    ) {}

    public record Ticket(
            String id,
            String provider,
            String title,
            String status,
            String service,
            String priority,
            Instant updatedAt,
            String url,
            String snippet
    ) {}

    public record ErrorIssue(
            String id,
            String provider,
            String title,
            String service,
            String culprit,
            int count,
            Instant lastSeen,
            String url,
            String sample
    ) {}

    public record LogLine(Instant at, String service, String level, String message, String provider) {}

    public record MetricPoint(String name, double value, String unit, Instant at) {}

    public record MetricSnapshot(
            String service,
            String provider,
            Instant windowStart,
            Instant windowEnd,
            List<MetricPoint> points,
            String summary
    ) {}

    public record CmdbCi(
            String id,
            String name,
            String sysClassName,
            String operationalStatus,
            String shortDescription,
            String ipAddress,
            String fqdn,
            String provider
    ) {}

    public record ChangeEvent(
            String id,
            String provider,
            String service,
            String kind,
            String summary,
            Instant at,
            String actor
    ) {}

    public record ChatMessage(Instant at, String channel, String user, String text) {}

    public record ConnectorStatus(String id, String displayName, boolean enabled, List<String> capabilities, String detail) {}

    public record KbDocument(String id, String source, String title, String path, String text, List<String> allowedTeams) {
        public KbDocument(String id, String source, String title, String path, String text) {
            this(id, source, title, path, text, List.of());
        }
    }

    public record TraceEvent(
            String traceId,
            String provider,
            String service,
            String name,
            Instant startedAt,
            long durationMs,
            boolean error,
            String ref
    ) {}

    public record KbHit(
            String documentId,
            String title,
            String source,
            String path,
            String excerpt,
            double score
    ) {}

    public record Evidence(String kind, String provider, String summary, String ref) {}

    public record Hypothesis(
            int rank,
            String title,
            double confidence,
            String rationale,
            List<Evidence> evidence,
            List<KbHit> citations,
            List<String> nextChecks
    ) {}

    public record RootCauseReport(
            String disclaimer,
            String service,
            Instant windowStart,
            Instant windowEnd,
            List<Hypothesis> hypotheses,
            List<KbHit> relatedKnowledge
    ) {}

    public record CorrelationReport(
            String service,
            Instant windowStart,
            Instant windowEnd,
            List<Alert> alerts,
            List<Incident> incidents,
            List<ErrorIssue> errors,
            List<LogLine> logs,
            List<MetricSnapshot> metrics,
            List<ChangeEvent> changes,
            List<Ticket> tickets,
            List<ChatMessage> chat,
            List<TraceEvent> traces,
            List<String> connectorErrors,
            String summary
    ) {
        public CorrelationReport(
                String service,
                Instant windowStart,
                Instant windowEnd,
                List<Alert> alerts,
                List<Incident> incidents,
                List<ErrorIssue> errors,
                List<LogLine> logs,
                List<MetricSnapshot> metrics,
                List<ChangeEvent> changes,
                List<Ticket> tickets,
                List<ChatMessage> chat,
                List<String> connectorErrors,
                String summary
        ) {
            this(service, windowStart, windowEnd, alerts, incidents, errors, logs, metrics, changes, tickets, chat,
                    List.of(), connectorErrors, summary);
        }
    }
}
