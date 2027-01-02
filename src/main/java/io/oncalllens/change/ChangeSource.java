package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;

import java.time.Instant;
import java.util.List;

public interface ChangeSource {
    String name();

    String type();

    boolean enabled();

    /** Makes one small read-only request and throws if the address or credentials do not work. */
    default void probe() {
        throw new UnsupportedOperationException("no connection test");
    }

    List<ChangeRecord> changes(String service, Instant since, Instant until);
}
