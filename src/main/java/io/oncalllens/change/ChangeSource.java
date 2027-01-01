package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;

import java.time.Instant;
import java.util.List;

public interface ChangeSource {
    String name();

    String type();

    boolean enabled();

    List<ChangeRecord> changes(String service, Instant since, Instant until);
}
