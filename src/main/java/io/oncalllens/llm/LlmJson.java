package io.oncalllens.llm;

import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class LlmJson {
    private LlmJson() {}

    static List<Map<String, Object>> openAiMessages(List<LlmMessage> messages) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (LlmMessage message : messages) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("role", message.role());
            row.put("content", message.content());
            out.add(row);
        }
        return out;
    }

    static String openAiText(JsonNode root) {
        JsonNode choices = root.path("choices");
        if (choices.isArray() && choices.size() > 0) {
            return Jsons.text(choices.get(0).path("message"), "content");
        }
        return Jsons.text(root, "content", Jsons.text(root.path("message"), "content"));
    }

    static int usage(JsonNode root, String field, int fallback) {
        JsonNode usage = root.path("usage");
        if (usage.has(field) && usage.get(field).isNumber()) {
            return usage.get(field).asInt(fallback);
        }
        return fallback;
    }

    static int estimate(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        return Math.max(1, text.length() / 4);
    }
}
