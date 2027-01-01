package io.oncalllens.connector.api;

/**
 * Connector API version. Compatibility follows semantic versioning of this module.
 *
 * <ul>
 *   <li>The host accepts a plugin whose API major version equals {@link #MAJOR}.</li>
 *   <li>A plugin compiled against an older minor version of the same major line remains loadable.</li>
 *   <li>A plugin that requires a newer major version is rejected before any of its code runs.</li>
 * </ul>
 *
 * See {@code docs/connector-api.md} for the stability guarantee.
 */
public final class ConnectorApi {
    public static final int MAJOR = 1;
    public static final int MINOR = 0;
    public static final int PATCH = 0;
    public static final String VERSION = MAJOR + "." + MINOR + "." + PATCH;

    private ConnectorApi() {}

    public static boolean compatible(String providerVersion) {
        int[] parsed = parse(providerVersion);
        return parsed != null && parsed[0] == MAJOR;
    }

    public static void requireCompatible(String providerId, String providerVersion) {
        if (!compatible(providerVersion)) {
            throw new IncompatibleConnectorException(
                    "Connector " + providerId + " requires API " + providerVersion
                            + " which is not compatible with host API " + VERSION);
        }
    }

    static int[] parse(String version) {
        if (version == null || version.isBlank()) {
            return null;
        }
        String core = version.trim();
        int dash = core.indexOf('-');
        if (dash >= 0) {
            core = core.substring(0, dash);
        }
        String[] parts = core.split("\\.");
        if (parts.length < 1 || parts.length > 3) {
            return null;
        }
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            int patch = parts.length > 2 ? Integer.parseInt(parts[2]) : 0;
            if (major < 0 || minor < 0 || patch < 0) {
                return null;
            }
            return new int[] {major, minor, patch};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
