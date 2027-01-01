package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

public final class DemoChangeSource implements ChangeSource {
    private final DemoChangeCatalog catalog;

    public DemoChangeSource(Clock clock) {
        this.catalog = new DemoChangeCatalog(clock);
    }

    @Override public String name() { return "demo-changes"; }
    @Override public String type() { return "demo"; }
    @Override public boolean enabled() { return true; }

    @Override
    public List<ChangeRecord> changes(String service, Instant since, Instant until) {
        return catalog.changes().stream()
                .filter(item -> ChangeSupport.matches(service, item.service(), item.summary(), item.ref()))
                .filter(item -> ChangeSupport.inWindow(item.at(), since, until))
                .toList();
    }
}
