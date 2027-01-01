package io.oncalllens.connector.plugin;

import io.oncalllens.connector.api.Connector;

import java.net.URL;
import java.net.URLClassLoader;

/**
 * Child-first loader for one plugin jar. Connector API classes always come from the host
 * so SPI types are shared. Other plugin classes stay isolated from the application.
 */
public final class PluginClassLoader extends URLClassLoader {
    private final ClassLoader apiLoader;

    public PluginClassLoader(URL jar, ClassLoader apiLoader) {
        super(new URL[] {jar}, apiLoader);
        this.apiLoader = apiLoader == null ? Connector.class.getClassLoader() : apiLoader;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (shared(name)) {
            return apiLoader.loadClass(name);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                try {
                    loaded = findClass(name);
                } catch (ClassNotFoundException e) {
                    loaded = super.loadClass(name, false);
                }
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    private static boolean shared(String name) {
        return name.startsWith("java.")
                || name.startsWith("javax.")
                || name.startsWith("jdk.")
                || name.startsWith("io.oncalllens.connector.api.");
    }
}
