package io.oncalllens.kb;

import java.util.ArrayList;
import java.util.List;

public final class DocumentChunker {
    private final int maxChars;
    private final int overlap;

    public DocumentChunker() {
        this(900, 120);
    }

    public DocumentChunker(int maxChars, int overlap) {
        this.maxChars = maxChars;
        this.overlap = overlap;
    }

    public List<String> chunk(String text) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }
        String normalized = text.replace("\r\n", "\n").trim();
        String[] sections = normalized.split("(?m)(?=^#{1,3} )");
        StringBuilder current = new StringBuilder();
        for (String section : sections) {
            if (section.isBlank()) {
                continue;
            }
            if (current.length() + section.length() > maxChars && current.length() > 0) {
                chunks.add(current.toString().trim());
                String tail = current.substring(Math.max(0, current.length() - overlap));
                current = new StringBuilder(tail);
            }
            if (section.length() > maxChars) {
                flushLong(section, chunks);
                current = new StringBuilder();
            } else {
                current.append(section).append('\n');
            }
        }
        if (current.length() > 0) {
            chunks.add(current.toString().trim());
        }
        return chunks;
    }

    private void flushLong(String section, List<String> chunks) {
        int start = 0;
        while (start < section.length()) {
            int end = Math.min(section.length(), start + maxChars);
            chunks.add(section.substring(start, end).trim());
            if (end == section.length()) {
                break;
            }
            start = Math.max(end - overlap, start + 1);
        }
    }
}
