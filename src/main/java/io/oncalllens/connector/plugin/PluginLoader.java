package io.oncalllens.connector.plugin;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Connector;
import io.oncalllens.connector.api.ConnectorApi;
import io.oncalllens.connector.api.ConnectorContext;
import io.oncalllens.connector.api.ConnectorProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.ServiceLoader;

public final class PluginLoader implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(PluginLoader.class);

    private final List<PluginClassLoader> loaders = new ArrayList<>();
    private final List<LoadedPlugin> loaded = new ArrayList<>();

    public List<LoadedPlugin> loaded() {
        return List.copyOf(loaded);
    }

    public List<OpsConnector> loadClasspath(AppConfig config, Clock clock) {
        List<OpsConnector> connectors = new ArrayList<>();
        ServiceLoader<ConnectorProvider> providers = ServiceLoader.load(ConnectorProvider.class);
        for (ConnectorProvider provider : providers) {
            connectors.addAll(instantiate(provider, "classpath", "", config, clock, "classpath"));
        }
        return connectors;
    }

    public List<OpsConnector> loadDirectory(AppConfig config, Clock clock) {
        Path dir = Path.of(config.plugins.directory);
        if (!dir.isAbsolute()) {
            dir = Path.of("").toAbsolutePath().resolve(dir).normalize();
        }
        List<OpsConnector> connectors = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            log.info("Plugin directory {} is not present; no external connector jars loaded", dir);
            return connectors;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir, "*.jar")) {
            for (Path jar : stream) {
                connectors.addAll(loadJar(jar, config, clock));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to scan plugin directory " + dir, e);
        }
        return connectors;
    }

    private List<OpsConnector> loadJar(Path jar, AppConfig config, Clock clock) {
        String fileName = jar.getFileName().toString();
        String sha256 = sha256(jar);
        String pin = pinFor(config, fileName);
        if (config.plugins.requirePins && (pin == null || pin.isBlank())) {
            throw new IllegalStateException("Plugin " + fileName + " is not checksum-pinned and plugins.requirePins is true");
        }
        if (pin != null && !pin.isBlank() && !normalizePin(pin).equals(sha256)) {
            throw new IllegalStateException("Plugin " + fileName + " checksum mismatch");
        }
        try {
            URL url = jar.toUri().toURL();
            PluginClassLoader loader = new PluginClassLoader(url, Connector.class.getClassLoader());
            loaders.add(loader);
            List<OpsConnector> connectors = new ArrayList<>();
            ServiceLoader<ConnectorProvider> providers = ServiceLoader.load(ConnectorProvider.class, loader);
            int count = 0;
            for (ConnectorProvider provider : providers) {
                count++;
                List<OpsConnector> created = instantiate(provider, fileName, sha256, config, clock, "plugin");
                connectors.addAll(created);
            }
            if (count == 0) {
                loaded.add(new LoadedPlugin(fileName, sha256, "", "", List.of(), "skipped",
                        "No ConnectorProvider service declaration"));
                log.warn("Plugin jar {} has no ConnectorProvider", fileName);
            }
            return connectors;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load plugin " + fileName + ": " + e.getMessage(), e);
        }
    }

    private List<OpsConnector> instantiate(ConnectorProvider provider, String jar, String sha256,
                                           AppConfig config, Clock clock, String origin) {
        String providerName = provider.getClass().getName();
        try {
            ConnectorApi.requireCompatible(providerName, provider.apiVersion());
        } catch (RuntimeException e) {
            loaded.add(new LoadedPlugin(jar, sha256, providerName, provider.apiVersion(), List.of(), "rejected", e.getMessage()));
            log.warn("Rejected connector provider {}: {}", providerName, e.getMessage());
            return List.of();
        }
        Map<String, String> values = new LinkedHashMap<>();
        // Provider-level config is keyed by provider class or by connector id after creation.
        Map<String, String> shared = config.plugins.config.getOrDefault(providerName, Map.of());
        values.putAll(shared);
        ConnectorContext bootstrap = new MapConnectorContext(providerName, values, clock);
        List<Connector> created;
        try {
            created = provider.create(bootstrap);
        } catch (RuntimeException e) {
            loaded.add(new LoadedPlugin(jar, sha256, providerName, provider.apiVersion(), List.of(), "failed", e.getMessage()));
            log.warn("Connector provider {} failed to create connectors: {}", providerName, e.getMessage());
            return List.of();
        }
        List<OpsConnector> connectors = new ArrayList<>();
        if (created != null) {
            for (Connector connector : created) {
                if (connector == null) {
                    continue;
                }
                Map<String, String> connectorConfig = config.plugins.config.getOrDefault(connector.id(), values);
                List<String> errors = connector.configSchema().validate(connectorConfig);
                if (!errors.isEmpty() && !connectorConfig.isEmpty()) {
                    log.warn("Connector {} config: {}", connector.id(), String.join("; ", errors));
                }
                OpsConnector ops = connector instanceof OpsConnector existing
                        ? existing
                        : new ConnectorAdapter(connector);
                if (ops.enabled()) {
                    connectors.add(ops);
                }
                log.info("Loaded {} connector {} ({}) api={} origin={} jar={}",
                        origin, ops.id(), ops.displayName(), provider.apiVersion(),
                        ops.descriptor().origin(), jar);
            }
        }
        loaded.add(new LoadedPlugin(jar, sha256, providerName, provider.apiVersion(), List.copyOf(connectors),
                "loaded", connectors.size() + " connector(s)"));
        return connectors;
    }

    private static String pinFor(AppConfig config, String fileName) {
        String pin = config.plugins.pins.get(fileName);
        if (pin != null) {
            return pin;
        }
        return config.plugins.pins.get(fileName.toLowerCase(Locale.ROOT));
    }

    static String normalizePin(String pin) {
        String value = pin.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("sha256:")) {
            value = value.substring("sha256:".length());
        }
        return value;
    }

    public static String sha256(Path jar) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = Files.newInputStream(jar)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    digest.update(buffer, 0, read);
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to checksum " + jar, e);
        }
    }

    @Override
    public void close() {
        for (PluginClassLoader loader : loaders) {
            try {
                loader.close();
            } catch (IOException ignored) {
            }
        }
        loaders.clear();
    }
}
