package io.oncalllens.json;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Small JSONPath subset for declarative connectors: {@code $}, {@code $.a.b}, {@code $.a[0]},
 * {@code $.items[*]}, and {@code $.items[*].id}.
 */
public final class JsonPath {
    private JsonPath() {}

    public static List<JsonNode> readAll(JsonNode root, String path) {
        if (root == null) {
            return List.of();
        }
        String normalized = normalize(path);
        List<JsonNode> current = new ArrayList<>();
        current.add(root);
        if (normalized.equals("$")) {
            return current;
        }
        String rest = normalized.startsWith("$.") ? normalized.substring(2) : normalized.substring(1);
        for (String token : split(rest)) {
            List<JsonNode> next = new ArrayList<>();
            for (JsonNode node : current) {
                next.addAll(step(node, token));
            }
            current = next;
            if (current.isEmpty()) {
                return List.of();
            }
        }
        return current;
    }

    public static JsonNode read(JsonNode root, String path) {
        List<JsonNode> all = readAll(root, path);
        return all.isEmpty() ? null : all.getFirst();
    }

    public static String text(JsonNode root, String path) {
        JsonNode node = read(root, path);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return "";
        }
        if (node.isValueNode()) {
            return node.asString("");
        }
        return node.toString();
    }

    private static String normalize(String path) {
        if (path == null || path.isBlank() || "$".equals(path.trim())) {
            return "$";
        }
        String trimmed = path.trim();
        if (trimmed.startsWith("$")) {
            return trimmed;
        }
        if (trimmed.startsWith(".")) {
            return "$" + trimmed;
        }
        return "$." + trimmed;
    }

    private static List<String> split(String rest) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int depth = 0;
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
            }
            if (c == '.' && depth == 0) {
                if (!current.isEmpty()) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            tokens.add(current.toString());
        }
        return tokens;
    }

    private static List<JsonNode> step(JsonNode node, String token) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return List.of();
        }
        int bracket = token.indexOf('[');
        String field = bracket < 0 ? token : token.substring(0, bracket);
        JsonNode target = node;
        if (!field.isBlank()) {
            target = node.get(field);
            if (target == null) {
                return List.of();
            }
        }
        if (bracket < 0) {
            return List.of(target);
        }
        List<JsonNode> out = new ArrayList<>();
        String indexes = token.substring(bracket);
        int cursor = 0;
        JsonNode current = target;
        while (cursor < indexes.length()) {
            int end = indexes.indexOf(']', cursor);
            if (end < 0) {
                return List.of();
            }
            String inside = indexes.substring(cursor + 1, end);
            if ("*".equals(inside)) {
                if (current != null && current.isArray()) {
                    current.forEach(out::add);
                }
                return out;
            }
            try {
                int index = Integer.parseInt(inside);
                if (current == null || !current.isArray() || index < 0 || index >= current.size()) {
                    return List.of();
                }
                current = current.get(index);
            } catch (NumberFormatException e) {
                return List.of();
            }
            cursor = end + 1;
        }
        if (current != null) {
            out.add(current);
        }
        return out;
    }
}
