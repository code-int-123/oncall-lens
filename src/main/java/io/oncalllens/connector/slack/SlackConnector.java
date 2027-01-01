package io.oncalllens.connector.slack;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.http.ConnectorException;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.connector.api.model.ChatMessage;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class SlackConnector implements OpsConnector {
    private final AppConfig.Slack config;
    private final JsonHttp http;

    public SlackConnector(AppConfig.Slack config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String id() { return "slack"; }
    @Override public String displayName() { return "Slack"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() { return EnumSet.of(Capability.CHAT); }

    @Override
    public List<ChatMessage> channelHistory(String channel, Instant since, int limit) {
        String channelId = resolveChannel(channel);
        String cursor = "";
        java.util.Set<String> seenCursors = new java.util.HashSet<>();
        List<ChatMessage> messages = new ArrayList<>();
        int pageSize = limit <= 0 ? 50 : limit;
        for (int page = 0; page < 5; page++) {
            String url = ConnectorSupport.trimSlash(config.apiBase) + "/api/conversations.history?channel=" + JsonHttp.enc(channelId)
                    + "&limit=" + pageSize;
            if (since != null) {
                url += "&oldest=" + since.getEpochSecond();
            }
            if (!cursor.isBlank()) {
                url += "&cursor=" + JsonHttp.enc(cursor);
            }
            JsonNode root = http.get(url, ConnectorSupport.bearer(config.botToken));
            if (!root.path("ok").asBoolean(false)) {
                throw new ConnectorException("Slack conversations.history failed: " + root.path("error").asString("unknown"));
            }
            for (JsonNode node : Jsons.array(root, "messages")) {
                double ts = Double.parseDouble(Jsons.text(node, "ts", "0"));
                messages.add(new ChatMessage(
                        Instant.ofEpochMilli((long) (ts * 1000)),
                        channel,
                        Jsons.text(node, "user", Jsons.text(node, "username", "unknown")),
                        Jsons.text(node, "text")
                ));
            }
            cursor = root.path("response_metadata").path("next_cursor").asString("");
            if (cursor.isBlank() || !seenCursors.add(cursor)) {
                break;
            }
        }
        return messages;
    }

    private String resolveChannel(String channel) {
        if (channel == null || channel.isBlank()) {
            throw new ConnectorException("channel is required");
        }
        if (channel.startsWith("C") || channel.startsWith("G")) {
            return channel;
        }
        String name = channel.startsWith("#") ? channel.substring(1) : channel;
        JsonNode root = http.get(ConnectorSupport.trimSlash(config.apiBase) + "/api/conversations.list?limit=200&types=public_channel,private_channel",
                ConnectorSupport.bearer(config.botToken));
        if (!root.path("ok").asBoolean(false)) {
            throw new ConnectorException("Slack conversations.list failed: " + root.path("error").asString("unknown"));
        }
        for (JsonNode node : Jsons.array(root, "channels")) {
            if (name.equalsIgnoreCase(Jsons.text(node, "name"))) {
                return Jsons.text(node, "id");
            }
        }
        return name;
    }
}
