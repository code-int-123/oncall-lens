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
                messages.add(toMessage(channel, node));
                if (node.path("reply_count").asInt(0) > 0) {
                    messages.addAll(threadReplies(channel, channelId, Jsons.text(node, "ts")));
                }
            }
            cursor = root.path("response_metadata").path("next_cursor").asString("");
            if (cursor.isBlank() || !seenCursors.add(cursor)) {
                break;
            }
        }
        return messages;
    }

    private List<ChatMessage> threadReplies(String channel, String channelId, String threadTs) {
        List<ChatMessage> replies = new ArrayList<>();
        if (threadTs == null || threadTs.isBlank()) {
            return replies;
        }
        try {
            String url = ConnectorSupport.trimSlash(config.apiBase) + "/api/conversations.replies?channel="
                    + JsonHttp.enc(channelId) + "&ts=" + JsonHttp.enc(threadTs);
            JsonNode root = http.get(url, ConnectorSupport.bearer(config.botToken));
            if (!root.path("ok").asBoolean(false)) {
                return replies;
            }
            boolean parent = true;
            for (JsonNode node : Jsons.array(root, "messages")) {
                if (parent) {
                    parent = false;
                    continue;
                }
                replies.add(toMessage(channel, node));
            }
        } catch (RuntimeException ignored) {
            // Thread replies are optional; the parent message is already recorded.
        }
        return replies;
    }

    private static ChatMessage toMessage(String channel, JsonNode node) {
        double ts = Double.parseDouble(Jsons.text(node, "ts", "0"));
        String text = Jsons.text(node, "text");
        String subtype = Jsons.text(node, "subtype");
        if ("message_deleted".equals(subtype) || node.path("hidden").asBoolean(false)) {
            text = "[deleted] " + text;
        } else if (node.has("edited") || "message_changed".equals(subtype)) {
            String edited = node.path("message").path("text").asString("");
            text = "[edited] " + (edited.isBlank() ? text : edited);
        }
        String thread = Jsons.text(node, "thread_ts");
        if (!thread.isBlank() && !thread.equals(Jsons.text(node, "ts"))) {
            text = "[thread] " + text;
        }
        return new ChatMessage(
                Instant.ofEpochMilli((long) (ts * 1000)),
                channel,
                Jsons.text(node, "user", Jsons.text(node, "username", "unknown")),
                text
        );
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

    @Override
    public void probe() {
        JsonNode root = http.get(ConnectorSupport.trimSlash(config.apiBase) + "/api/auth.test",
                ConnectorSupport.bearer(config.botToken));
        if (!root.path("ok").asBoolean(false)) {
            throw new ConnectorException("Slack auth.test failed: " + root.path("error").asString("unknown"));
        }
    }
}
