package io.oncalllens.connector.plugin;

import io.oncalllens.connector.OpsConnector;

import java.util.List;

public record LoadedPlugin(
        String jar,
        String sha256,
        String provider,
        String apiVersion,
        List<OpsConnector> connectors,
        String status,
        String detail
) {}
