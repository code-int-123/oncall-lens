package io.oncalllens.connector.api;

import java.util.List;

/**
 * ServiceLoader entry point. A plugin jar declares implementations in
 * {@code META-INF/services/io.oncalllens.connector.api.ConnectorProvider}.
 */
public interface ConnectorProvider {
    /** API version this provider was compiled against, for example {@code 1.0.0}. */
    String apiVersion();

    List<Connector> create(ConnectorContext context);
}
