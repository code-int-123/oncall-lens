package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.model.ChatMessage;

import java.time.Instant;
import java.util.List;

public interface ChatSource {
    default List<ChatMessage> channelHistory(String channel, Instant since, int limit) {
        return List.of();
    }
}
