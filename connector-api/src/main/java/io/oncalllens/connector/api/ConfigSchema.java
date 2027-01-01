package io.oncalllens.connector.api;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public record ConfigSchema(List<ConfigField> fields) {
    public ConfigSchema {
        fields = fields == null ? List.of() : List.copyOf(fields);
    }

    public static ConfigSchema empty() {
        return new ConfigSchema(List.of());
    }

    public static ConfigSchema of(ConfigField... fields) {
        return new ConfigSchema(List.of(fields));
    }

    /**
     * Returns human-readable validation errors. An empty list means the values satisfy the schema.
     * Secret values are not echoed.
     */
    public List<String> validate(Map<String, String> values) {
        Map<String, String> safe = values == null ? Map.of() : values;
        List<String> errors = new ArrayList<>();
        for (ConfigField field : fields) {
            String value = safe.get(field.name());
            if (field.required() && (value == null || value.isBlank())) {
                errors.add("missing required config '" + field.name() + "'");
                continue;
            }
            if (value == null || value.isBlank()) {
                continue;
            }
            if ("integer".equals(field.type())) {
                try {
                    Integer.parseInt(value);
                } catch (NumberFormatException e) {
                    errors.add("config '" + field.name() + "' must be an integer");
                }
            } else if ("boolean".equals(field.type())) {
                String v = value.trim().toLowerCase();
                if (!v.equals("true") && !v.equals("false") && !v.equals("1") && !v.equals("0")
                        && !v.equals("yes") && !v.equals("no")) {
                    errors.add("config '" + field.name() + "' must be a boolean");
                }
            } else if ("url".equals(field.type()) && !(value.startsWith("http://") || value.startsWith("https://"))) {
                errors.add("config '" + field.name() + "' must be an http or https URL");
            }
        }
        return errors;
    }
}
