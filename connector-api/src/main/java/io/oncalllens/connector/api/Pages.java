package io.oncalllens.connector.api;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Collects pages until the source is exhausted, the item cap is reached, or maxPages is hit. */
public final class Pages {
    private Pages() {}

    @FunctionalInterface
    public interface PageLoader<T> {
        Page<T> load(String cursor, int pageIndex);
    }

    public static <T> List<T> collect(PageLoader<T> loader, int maxPages, int maxItems) {
        if (loader == null) {
            return List.of();
        }
        int pages = Math.max(1, maxPages);
        int cap = Math.max(1, maxItems);
        List<T> out = new ArrayList<>();
        String cursor = null;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < pages && out.size() < cap; i++) {
            Page<T> page = loader.load(cursor, i);
            if (page == null || page.items().isEmpty()) {
                break;
            }
            for (T item : page.items()) {
                out.add(item);
                if (out.size() >= cap) {
                    return List.copyOf(out);
                }
            }
            if (!page.hasMore()) {
                break;
            }
            cursor = page.nextCursor();
            if (cursor == null || cursor.isBlank() || !seen.add(cursor)) {
                break;
            }
        }
        return List.copyOf(out);
    }

    public static <T> List<T> mapPages(List<List<T>> pages, int maxItems) {
        List<T> out = new ArrayList<>();
        if (pages == null) {
            return out;
        }
        for (List<T> page : pages) {
            if (page == null) {
                continue;
            }
            for (T item : page) {
                out.add(item);
                if (out.size() >= maxItems) {
                    return List.copyOf(out);
                }
            }
        }
        return List.copyOf(out);
    }

    public static String nextPageCursor(int pageIndex) {
        return Integer.toString(pageIndex + 1);
    }

    public static int pageNumber(String cursor, int fallback) {
        if (cursor == null || cursor.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(cursor);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static <S, T> List<T> map(List<S> source, Function<S, T> mapper) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        List<T> out = new ArrayList<>(source.size());
        for (S item : source) {
            out.add(mapper.apply(item));
        }
        return out;
    }
}
