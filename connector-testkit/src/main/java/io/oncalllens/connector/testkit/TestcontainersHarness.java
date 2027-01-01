package io.oncalllens.connector.testkit;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Optional Testcontainers harness for connectors that need a real process.
 * Docker must be available. The main oncall-lens jar does not depend on this class.
 */
public final class TestcontainersHarness implements AutoCloseable {
    private final GenericContainer<?> container;

    public TestcontainersHarness(String image, int port) {
        this.container = new GenericContainer<>(DockerImageName.parse(image)).withExposedPorts(port);
        this.container.start();
    }

    public GenericContainer<?> container() {
        return container;
    }

    public String host() {
        return container.getHost();
    }

    public int mappedPort(int port) {
        return container.getMappedPort(port);
    }

    @Override
    public void close() {
        container.stop();
    }
}
