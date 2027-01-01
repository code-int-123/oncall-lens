package io.oncalllens.change;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class ChangeModels {
    private ChangeModels() {}

    public record ChangeRecord(
            String id,
            String source,
            String service,
            String kind,
            String summary,
            Instant at,
            String actor,
            String ref
    ) {}

    public record TraceSummary(
            String traceId,
            String source,
            String service,
            String name,
            Instant startedAt,
            long durationMs,
            boolean error,
            String ref
    ) {}

    public record TraceDetail(
            String traceId,
            String source,
            List<Map<String, Object>> spans,
            String ref
    ) {}

    public record WhatChangedReport(
            List<String> services,
            Instant windowStart,
            Instant windowEnd,
            List<ChangeRecord> changes,
            List<TraceSummary> traces,
            List<String> errors
    ) {}
}
