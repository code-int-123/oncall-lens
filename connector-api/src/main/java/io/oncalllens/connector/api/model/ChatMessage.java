package io.oncalllens.connector.api.model;

import java.time.Instant;

public record ChatMessage(Instant at, String channel, String user, String text) {}
