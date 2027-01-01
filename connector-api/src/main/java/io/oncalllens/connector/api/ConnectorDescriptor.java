package io.oncalllens.connector.api;

import java.util.Set;

public record ConnectorDescriptor(
        String id,
        String displayName,
        String version,
        String apiVersion,
        Set<Capability> capabilities,
        ConfigSchema schema,
        String origin
) {
    public ConnectorDescriptor {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("connector id is required");
        }
        displayName = displayName == null || displayName.isBlank() ? id : displayName;
        version = version == null || version.isBlank() ? "0.0.0" : version;
        apiVersion = apiVersion == null || apiVersion.isBlank() ? ConnectorApi.VERSION : apiVersion;
        capabilities = capabilities == null ? Set.of() : Set.copyOf(capabilities);
        schema = schema == null ? ConfigSchema.empty() : schema;
        origin = origin == null || origin.isBlank() ? "plugin" : origin;
    }
}
