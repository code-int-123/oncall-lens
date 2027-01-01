package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.change.ChangeModels.TraceSummary;
import io.oncalllens.change.ChangeModels.WhatChangedReport;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.ChangeEvent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class WhatChangedService {
    private final ChangeRegistry changes;
    private final ConnectorRegistry connectors;

    public WhatChangedService(ChangeRegistry changes, ConnectorRegistry connectors) {
        this.changes = changes;
        this.connectors = connectors;
    }

    public WhatChangedReport query(List<String> services, Instant since, Instant until) {
        Instant windowEnd = until == null ? Instant.now() : until;
        Instant windowStart = since == null ? windowEnd.minusSeconds(180 * 60L) : since;
        List<String> resolved = services == null || services.isEmpty() ? List.of("") : services;
        List<String> errors = new ArrayList<>();
        List<ChangeRecord> merged = new ArrayList<>();
        List<TraceSummary> traces = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String service : resolved) {
            String filter = service == null || service.isBlank() ? null : service;
            for (ChangeRecord record : changes.changes(filter, windowStart, windowEnd, errors)) {
                if (seen.add(record.source() + ":" + record.id() + ":" + record.kind())) {
                    merged.add(record);
                }
            }
            if (connectors != null) {
                Queries.ChangeQuery query = new Queries.ChangeQuery(filter, windowStart, windowEnd);
                for (OpsConnector connector : connectors.with(Capability.CHANGES)) {
                    try {
                        for (ChangeEvent event : connector.recentChanges(query)) {
                            if (seen.add(event.provider() + ":" + event.id() + ":" + event.kind())) {
                                merged.add(new ChangeRecord(event.id(), event.provider(), event.service(), event.kind(),
                                        event.summary(), event.at(), event.actor(), event.id()));
                            }
                        }
                    } catch (RuntimeException e) {
                        errors.add(connector.id() + ": " + e.getMessage());
                    }
                }
            }
            traces.addAll(changes.traces(filter, null, windowStart, windowEnd, 20, errors));
        }
        merged.sort((a, b) -> {
            if (a.at() == null && b.at() == null) {
                return 0;
            }
            if (a.at() == null) {
                return 1;
            }
            if (b.at() == null) {
                return -1;
            }
            return a.at().compareTo(b.at());
        });
        List<String> names = new ArrayList<>();
        for (String service : resolved) {
            if (service != null && !service.isBlank()) {
                names.add(service);
            }
        }
        return new WhatChangedReport(names, windowStart, windowEnd, merged, traces, errors);
    }
}
