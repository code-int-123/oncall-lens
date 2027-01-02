package io.oncalllens.metrics;

import io.oncalllens.metrics.MetricsModels.AnomalyReport;
import io.oncalllens.metrics.MetricsModels.QueryResult;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Pluggable metrics backend. Implementations use official HTTP APIs and the JDK client.
 */
public interface MetricsSource {
    String name();

    String type();

    boolean enabled();

    /** Makes one small read-only request and throws if the address or credentials do not work. */
    default void probe() {
        throw new UnsupportedOperationException("no connection test");
    }

    QueryResult queryInstant(String query, Instant time);

    QueryResult queryRange(String query, Instant start, Instant end, String step);

    List<Map<String, String>> listSeries(String match, Instant start, Instant end);

    List<String> listLabels(String match);

    AnomalyReport detectAnomalies(String service, String query, Instant incidentAt, int windowMinutes);

    default List<Map<String, Object>> queryLogs(String query, String service, Instant start, Instant end, int limit) {
        return List.of();
    }
}
