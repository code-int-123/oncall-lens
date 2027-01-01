package io.oncalllens.connector.plugin;

/**
 * Write methods on guarded connectors run only while the host has opened this gate.
 * MCP write tools open the gate after approval. A plugin cannot open it.
 */
public final class WriteGate {
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private WriteGate() {}

    public static void open() {
        DEPTH.set(DEPTH.get() + 1);
    }

    public static void close() {
        int depth = DEPTH.get() - 1;
        if (depth <= 0) {
            DEPTH.remove();
        } else {
            DEPTH.set(depth);
        }
    }

    public static boolean isOpen() {
        return DEPTH.get() > 0;
    }

    public static void require(String action) {
        if (!isOpen()) {
            throw new SecurityException(action + " is blocked until the host write gate is open");
        }
    }

    public static <T> T call(java.util.function.Supplier<T> action) {
        open();
        try {
            return action.get();
        } finally {
            close();
        }
    }
}
