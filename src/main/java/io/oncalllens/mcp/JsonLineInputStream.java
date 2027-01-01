package io.oncalllens.mcp;

import io.oncalllens.json.Jsons;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Drops stdio lines that are not JSON so one malformed JSON-RPC message cannot
 * stop the MCP session.
 */
public final class JsonLineInputStream extends InputStream {
    private final InputStream in;
    private ByteArrayInputStream pending = new ByteArrayInputStream(new byte[0]);

    public JsonLineInputStream(InputStream in) {
        this.in = in;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }
        int first = read();
        if (first < 0) {
            return -1;
        }
        buffer[offset] = (byte) first;
        int count = 1;
        while (count < length) {
            int next = pending.read();
            if (next < 0) {
                break;
            }
            buffer[offset + count] = (byte) next;
            count++;
        }
        return count;
    }

    @Override
    public int read() throws IOException {
        while (true) {
            int next = pending.read();
            if (next >= 0) {
                return next;
            }
            String line = readLine();
            if (line == null) {
                return -1;
            }
            if (line.isBlank() || isJson(line)) {
                pending = new ByteArrayInputStream((line + "\n").getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    private String readLine() throws IOException {
        java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream();
        while (true) {
            int next = in.read();
            if (next < 0) {
                return line.size() == 0 ? null : line.toString(StandardCharsets.UTF_8);
            }
            if (next == '\n') {
                return line.toString(StandardCharsets.UTF_8);
            }
            if (next != '\r') {
                line.write(next);
            }
        }
    }

    static boolean isJson(String line) {
        try {
            Jsons.parse(line);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }
}
