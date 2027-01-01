package io.oncalllens.metrics;

import io.oncalllens.metrics.MetricsModels.AnomalyReport;
import io.oncalllens.metrics.MetricsModels.QueryResult;
import io.oncalllens.metrics.MetricsModels.Sample;
import io.oncalllens.metrics.MetricsModels.Series;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class DemoMetricsSource implements MetricsSource {
    private final Clock clock;

    public DemoMetricsSource(Clock clock) {
        this.clock = clock;
    }

    @Override public String name() { return "demo"; }
    @Override public String type() { return "demo"; }
    @Override public boolean enabled() { return true; }

    @Override
    public QueryResult queryInstant(String query, Instant time) {
        Instant at = time == null ? clock.instant() : time;
        return new QueryResult(name(), query, "instant", List.of(series(at.minusSeconds(60), at)));
    }

    @Override
    public QueryResult queryRange(String query, Instant start, Instant end, String step) {
        Instant until = end == null ? clock.instant() : end;
        Instant since = start == null ? until.minusSeconds(3600) : start;
        return new QueryResult(name(), query, "range", List.of(series(since, until)));
    }

    @Override
    public List<Map<String, String>> listSeries(String match, Instant start, Instant end) {
        return List.of(Map.of("__name__", "http_request_duration_p99_seconds", "service", "checkout-api"));
    }

    @Override
    public List<String> listLabels(String match) {
        return List.of("__name__", "service", "env");
    }

    @Override
    public AnomalyReport detectAnomalies(String service, String query, Instant incidentAt, int windowMinutes) {
        Instant at = incidentAt == null ? clock.instant().minusSeconds(38 * 60L) : incidentAt;
        int window = windowMinutes <= 0 ? 60 : windowMinutes;
        Instant start = at.minusSeconds(window * 60L);
        Instant end = at.plusSeconds(10 * 60L);
        QueryResult range = queryRange(query, start, end, "60s");
        var anomalies = AnomalyDetector.detect(range.series(), at);
        return new AnomalyReport(name(), service == null ? "checkout-api" : service, start, end, at, anomalies,
                anomalies.isEmpty()
                        ? "No heuristic metric anomalies stood out around the incident window."
                        : anomalies.size() + " heuristic metric anomaly(ies) around the incident window.");
    }

    private Series series(Instant start, Instant end) {
        List<Sample> samples = new ArrayList<>();
        Instant cursor = start;
        Instant spikeAt = clock.instant().minusSeconds(38 * 60L);
        while (!cursor.isAfter(end)) {
            double value = cursor.isBefore(spikeAt) ? 0.42 : 2.8;
            samples.add(new Sample(cursor, value));
            cursor = cursor.plusSeconds(60);
        }
        return new Series("http_request_duration_p99_seconds", Map.of("service", "checkout-api", "env", "prod"), samples);
    }
}
