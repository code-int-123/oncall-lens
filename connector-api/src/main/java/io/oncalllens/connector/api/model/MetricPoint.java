package io.oncalllens.connector.api.model;

import java.time.Instant;

public record MetricPoint(String name, double value, String unit, Instant at) {}
