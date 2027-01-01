package io.oncalllens.model;

import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.MetricSnapshot;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.api.model.TraceEvent;

import java.time.Instant;
import java.util.List;

public final class Models {
    private Models() {}

    public record ConnectorStatus(String id, String displayName, boolean enabled, List<String> capabilities, String detail) {}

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
