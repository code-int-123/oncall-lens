package io.oncalllens.report;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Small Mustache subset: {{var}}, {{{var}}}, {{#section}}, {{^section}}, {{.}}.
 * No extra template dependency is added to the jar.
 */
public final class MustacheRenderer {
    // Triple-brace tags must be tried first. The double-brace alternative also matches {{{name}}}
    // and would otherwise treat the leading brace as part of the variable name.
    private static final Pattern TAG = Pattern.compile("\\{\\{\\{\\s*([^}]+?)\\s*\\}\\}\\}|\\{\\{\\s*([#^/]?[^}]+?)\\s*\\}\\}");

    public String render(String template, Object context) {
        return renderSection(template == null ? "" : template, context, context);
    }

    private String renderSection(String template, Object context, Object root) {
        Matcher matcher = TAG.matcher(template);
        StringBuilder out = new StringBuilder();
        int cursor = 0;
        while (matcher.find()) {
            out.append(template, cursor, matcher.start());
            if (matcher.group(1) != null) {
                out.append(stringify(resolve(matcher.group(1).trim(), context, root)));
                cursor = matcher.end();
                continue;
            }
            String tag = matcher.group(2).trim();
            if (tag.startsWith("#") || tag.startsWith("^")) {
                boolean inverted = tag.startsWith("^");
                String name = tag.substring(1).trim();
                int[] close = findClose(template, matcher.end(), name);
                String inner = template.substring(matcher.end(), close[0]);
                Object value = resolve(name, context, root);
                if (inverted) {
                    if (isEmpty(value)) {
                        out.append(renderSection(inner, context, root));
                    }
                } else if (value instanceof Iterable<?> iterable) {
                    for (Object item : iterable) {
                        out.append(renderSection(inner, item, root));
                    }
                } else if (!isEmpty(value)) {
                    Object next = value instanceof Map<?, ?> || value instanceof Iterable<?> ? value : context;
                    out.append(renderSection(inner, next, root));
                }
                cursor = close[1];
                matcher.region(cursor, template.length());
                continue;
            }
            if (tag.startsWith("/")) {
                cursor = matcher.end();
                continue;
            }
            Object value = ".".equals(tag) ? context : resolve(tag, context, root);
            out.append(stringify(value));
            cursor = matcher.end();
        }
        out.append(template.substring(cursor));
        return out.toString();
    }

    /** Start and end of the matching close tag. An unclosed section runs to the end of the template. */
    private static int[] findClose(String template, int from, String name) {
        Matcher tags = Pattern.compile("\\{\\{\\s*([#^/])\\s*" + Pattern.quote(name) + "\\s*\\}\\}").matcher(template);
        int depth = 1;
        int at = from;
        while (tags.find(at)) {
            depth += "/".equals(tags.group(1)) ? -1 : 1;
            if (depth == 0) {
                return new int[]{tags.start(), tags.end()};
            }
            at = tags.end();
        }
        return new int[]{template.length(), template.length()};
    }

    @SuppressWarnings("unchecked")
    private static Object resolve(String path, Object context, Object root) {
        if (path == null || path.isBlank()) {
            return "";
        }
        Object current = lookup(path, context);
        if (current == null && context != root) {
            current = lookup(path, root);
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    private static Object lookup(String path, Object context) {
        Object current = context;
        for (String part : path.split("\\.")) {
            if (!(current instanceof Map<?, ?> map)) {
                return null;
            }
            current = ((Map<String, Object>) map).get(part);
        }
        return current;
    }

    private static boolean isEmpty(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof Boolean b) {
            return !b;
        }
        if (value instanceof CharSequence s) {
            return s.isEmpty();
        }
        if (value instanceof Iterable<?> iterable) {
            return !iterable.iterator().hasNext();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        return false;
    }

    private static String stringify(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Iterable<?> iterable) {
            List<String> parts = new ArrayList<>();
            for (Object item : iterable) {
                parts.add(stringify(item));
            }
            return String.join(", ", parts);
        }
        return String.valueOf(value);
    }
}
