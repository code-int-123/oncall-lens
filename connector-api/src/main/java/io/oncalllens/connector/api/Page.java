package io.oncalllens.connector.api;

import java.util.List;

public record Page<T>(List<T> items, String nextCursor, boolean hasMore) {
    public Page {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public static <T> Page<T> last(List<T> items) {
        return new Page<>(items, null, false);
    }

    public static <T> Page<T> more(List<T> items, String nextCursor) {
        return new Page<>(items, nextCursor, true);
    }
}
