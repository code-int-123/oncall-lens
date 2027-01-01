package io.oncalllens.connector.api.model;

import java.time.Instant;

public record TimelineEvent(Instant at, String kind, String summary, String actor) {}
