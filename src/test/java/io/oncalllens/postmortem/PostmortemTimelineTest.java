package io.oncalllens.postmortem;

import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.model.Models.CorrelationReport;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PostmortemTimelineTest {
    @Test
    void sortsByInstantWhenFractionalSecondsDiffer() {
        Instant start = Instant.parse("2026-12-01T10:00:00Z");
        // "10:00:00Z" sorts after "10:00:00.500Z" as text, although it is earlier.
        CorrelationReport report = new CorrelationReport("checkout-api", start, start.plusSeconds(60),
                List.of(alert("undated", null), alert("later", start.plusMillis(500)), alert("earlier", start)),
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), "");
        assertEquals(List.of("earlier", "later", "undated"),
                PostmortemService.timeline(report).stream().map((Map<String, String> row) -> row.get("ref")).toList());
    }

    private static Alert alert(String id, Instant at) {
        return new Alert(id, "pagerduty", "latency", "checkout-api", "critical", "triggered", at, "", Map.of());
    }
}
