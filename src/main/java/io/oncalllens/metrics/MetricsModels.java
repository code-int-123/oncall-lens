package io.oncalllens.metrics;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class MetricsModels {
    private MetricsModels() {}

    public record Sample(Instant at, double value) {}

    public record Series(String name, Map<String, String> labels, List<Sample> samples) {}

    public record QueryResult(String source, String query, String kind, List<Series> series) {}

    public record Anomaly(
            String series,
            Instant at,
            double value,
            double baseline,
            double score,
            String reason
    ) {}

    public record AnomalyReport(
            String source,
            String service,
            Instant windowStart,
            Instant windowEnd,
            Instant incidentAt,
            List<Anomaly> anomalies,
            String summary
    ) {}

    public record SourceStatus(String name, String type, boolean enabled, String detail) {}
}
