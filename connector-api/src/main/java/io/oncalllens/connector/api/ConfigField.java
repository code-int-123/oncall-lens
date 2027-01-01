package io.oncalllens.connector.api;

/**
 * One configuration key a connector declares. The host validates required keys and documents the schema.
 */
public record ConfigField(
        String name,
        String type,
        boolean required,
        boolean secret,
        String description,
        String defaultValue
) {
    public ConfigField {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("config field name is required");
        }
        if (type == null || type.isBlank()) {
            type = "string";
        }
        if (description == null) {
            description = "";
        }
    }

    public static ConfigField required(String name, String description) {
        return new ConfigField(name, "string", true, false, description, null);
    }

    public static ConfigField secret(String name, String description) {
        return new ConfigField(name, "string", true, true, description, null);
    }

    public static ConfigField optional(String name, String description, String defaultValue) {
        return new ConfigField(name, "string", false, false, description, defaultValue);
    }
}
