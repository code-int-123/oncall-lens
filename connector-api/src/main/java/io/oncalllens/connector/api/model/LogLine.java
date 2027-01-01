package io.oncalllens.connector.api.model;

import java.time.Instant;

public record LogLine(Instant at, String service, String level, String message, String provider) {}
