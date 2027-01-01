package io.oncalllens.topology;

import java.time.Instant;
import java.util.List;

public final class TopologyModels {
    private TopologyModels() {}

    public record Edge(String from, String to, String kind, String source, Instant observedAt) {}

    public record Graph(List<String> services, List<Edge> edges, Instant at) {}
}
