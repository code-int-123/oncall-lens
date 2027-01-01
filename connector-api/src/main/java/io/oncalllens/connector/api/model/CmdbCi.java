package io.oncalllens.connector.api.model;

public record CmdbCi(
        String id,
        String name,
        String sysClassName,
        String operationalStatus,
        String shortDescription,
        String ipAddress,
        String fqdn,
        String provider
) {}
