package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.TraceDetail;
import io.oncalllens.change.ChangeModels.TraceSummary;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TraceSource {
    String name();

    String type();

    boolean enabled();

    /** Makes one small read-only request and throws if the address or credentials do not work. */
    default void probe() {
        throw new UnsupportedOperationException("no connection test");
    }

    List<TraceSummary> search(String service, String query, Instant since, Instant until, int limit);

    Optional<TraceDetail> get(String traceId);
}
