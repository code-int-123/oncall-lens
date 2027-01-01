package io.oncalllens.connector.api;

import java.time.Instant;

public final class Queries {
    private Queries() {}

    public record AlertQuery(String service, String severity, Instant since, Instant until, int limit) {
        public static AlertQuery defaults() {
            return new AlertQuery(null, null, null, null, 50);
        }
    }

    public record TicketQuery(String query, String service, String status, Instant since, int limit) {}

    public record ErrorQuery(String service, Instant since, Instant until, int limit) {}

    public record MetricQuery(String service, Instant since, Instant until) {}

    public record ChangeQuery(String service, Instant since, Instant until) {}

    public record TraceQuery(String service, String query, Instant since, Instant until, int limit) {}

    public record LogQuery(String service, String query, Instant since, Instant until, int limit) {}
}
