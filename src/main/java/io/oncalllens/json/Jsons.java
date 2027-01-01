package io.oncalllens.json;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Jsons {
    public static final JsonMapper MAPPER = JsonMapper.builder().build();

    private Jsons() {}

    public static JsonNode parse(String json) {
        if (json == null || json.isBlank()) {
            return MAPPER.readTree("{}");
        }
        return MAPPER.readTree(json);
    }

    public static String stringify(Object value) {
        return MAPPER.writeValueAsString(value);
    }

    public static String pretty(Object value) {
        return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(value);
    }

    public static String text(JsonNode node, String field) {
        if (node == null) {
            return "";
        }
        JsonNode child = node.get(field);
        if (child == null || child.isNull() || child.isMissingNode()) {
            return "";
        }
        return child.asString("");
    }

    public static String text(JsonNode node, String field, String fallback) {
        String value = text(node, field);
        return value.isBlank() ? fallback : value;
    }

    public static List<JsonNode> array(JsonNode node, String field) {
        List<JsonNode> out = new ArrayList<>();
        if (node == null) {
            return out;
        }
        JsonNode child = field == null ? node : node.get(field);
        if (child != null && child.isArray()) {
            child.forEach(out::add);
        }
        return out;
    }

    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return map;
    }
}
