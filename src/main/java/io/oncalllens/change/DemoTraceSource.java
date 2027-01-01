package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.TraceDetail;
import io.oncalllens.change.ChangeModels.TraceSummary;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public final class DemoTraceSource implements TraceSource {
    private final DemoChangeCatalog catalog;

    public DemoTraceSource(Clock clock) {
        this.catalog = new DemoChangeCatalog(clock);
    }

    @Override public String name() { return "demo-traces"; }
    @Override public String type() { return "demo"; }
    @Override public boolean enabled() { return true; }

    @Override
    public List<TraceSummary> search(String service, String query, Instant since, Instant until, int limit) {
        return catalog.traces().stream()
                .filter(item -> ChangeSupport.matches(service, item.service(), item.name()))
                .filter(item -> query == null || query.isBlank() || ChangeSupport.matches(query, item.name(), item.traceId(), item.service()))
                .filter(item -> ChangeSupport.inWindow(item.startedAt(), since, until))
                .limit(limit <= 0 ? 20 : limit)
                .toList();
    }

    @Override
    public Optional<TraceDetail> get(String traceId) {
        return catalog.traces().stream()
                .filter(item -> item.traceId().equals(traceId))
                .findFirst()
                .map(item -> catalog.trace(item.traceId()));
    }
}
