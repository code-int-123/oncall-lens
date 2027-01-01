package io.oncalllens.kb;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * SentencePiece precompiled charsmap used by HuggingFace Unigram tokenizers.
 */
final class PrecompiledCharsMap {
    private final int[] units;
    private final byte[] normalized;

    private PrecompiledCharsMap(int[] units, byte[] normalized) {
        this.units = units;
        this.normalized = normalized;
    }

    static PrecompiledCharsMap fromBase64(String encoded) {
        if (encoded == null || encoded.isBlank()) {
            return null;
        }
        byte[] blob = Base64.getDecoder().decode(encoded);
        if (blob.length < 8) {
            throw new IllegalStateException("precompiled_charsmap is too small");
        }
        int trieSize = ByteBuffer.wrap(blob, 0, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if (trieSize < 1024 || (trieSize & 0x3FF) != 0 || 4 + trieSize >= blob.length) {
            throw new IllegalStateException("precompiled_charsmap trie size is invalid");
        }
        int[] units = new int[trieSize / 4];
        ByteBuffer buf = ByteBuffer.wrap(blob, 4, trieSize).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < units.length; i++) {
            units[i] = buf.getInt();
        }
        byte[] normalized = new byte[blob.length - 4 - trieSize];
        System.arraycopy(blob, 4 + trieSize, normalized, 0, normalized.length);
        return new PrecompiledCharsMap(units, normalized);
    }

    String normalize(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(input.length());
        int i = 0;
        while (i < bytes.length) {
            Match match = longest(bytes, i);
            if (match != null) {
                out.append(readNormalized(match.value));
                i += match.length;
                continue;
            }
            int len = utf8Len(bytes, i);
            out.append(new String(bytes, i, len, StandardCharsets.UTF_8));
            i += len;
        }
        return out.toString();
    }

    private Match longest(byte[] bytes, int start) {
        int node = 0;
        int unit = units[node];
        node ^= offset(unit);
        Match best = null;
        for (int i = start; i < bytes.length; i++) {
            int label = bytes[i] & 0xFF;
            node ^= label;
            if (node < 0 || node >= units.length) {
                break;
            }
            unit = units[node];
            if (label(unit) != label) {
                break;
            }
            node ^= offset(unit);
            if (node < 0 || node >= units.length) {
                break;
            }
            if (hasLeaf(unit)) {
                best = new Match(i - start + 1, value(units[node]));
            }
        }
        return best;
    }

    private String readNormalized(int offset) {
        if (offset < 0 || offset >= normalized.length) {
            return "";
        }
        int end = offset;
        while (end < normalized.length && normalized[end] != 0) {
            end++;
        }
        return new String(normalized, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static int utf8Len(byte[] bytes, int i) {
        int b = bytes[i] & 0xFF;
        if (b < 0x80) {
            return 1;
        }
        if ((b & 0xE0) == 0xC0) {
            return Math.min(2, bytes.length - i);
        }
        if ((b & 0xF0) == 0xE0) {
            return Math.min(3, bytes.length - i);
        }
        if ((b & 0xF8) == 0xF0) {
            return Math.min(4, bytes.length - i);
        }
        return 1;
    }

    private static boolean hasLeaf(int unit) {
        return ((unit >>> 8) & 1) == 1;
    }

    private static int value(int unit) {
        return unit & ((1 << 31) - 1);
    }

    private static int label(int unit) {
        return unit & ((1 << 31) | 0xFF);
    }

    private static int offset(int unit) {
        return (unit >>> 10) << ((unit & (1 << 9)) >>> 6);
    }

    private record Match(int length, int value) {}
}
