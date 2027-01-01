package io.oncalllens.kb;

import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Minimal BERT WordPiece tokenizer for the bundled MiniLM tokenizer.json.
 */
public final class BertWordPieceTokenizer {
    public static final int CLS = 101;
    public static final int SEP = 102;
    public static final int UNK = 100;

    private final Map<String, Integer> vocab;
    private final int maxInputCharsPerWord;
    private final String continuingPrefix;

    public BertWordPieceTokenizer(Map<String, Integer> vocab, int maxInputCharsPerWord, String continuingPrefix) {
        this.vocab = vocab;
        this.maxInputCharsPerWord = maxInputCharsPerWord;
        this.continuingPrefix = continuingPrefix;
    }

    public static BertWordPieceTokenizer loadDefault() {
        try (InputStream in = BertWordPieceTokenizer.class.getResourceAsStream("/all-minilm-l6-v2-q-tokenizer.json")) {
            if (in == null) {
                throw new IllegalStateException("Missing MiniLM tokenizer JSON on the classpath");
            }
            JsonNode root = Jsons.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            JsonNode model = root.path("model");
            Map<String, Integer> vocab = new HashMap<>();
            JsonNode vocabNode = model.path("vocab");
            for (Map.Entry<String, JsonNode> entry : vocabNode.properties()) {
                vocab.put(entry.getKey(), entry.getValue().asInt());
            }
            int maxChars = model.path("max_input_chars_per_word").asInt(100);
            String prefix = model.path("continuing_subword_prefix").asString("##");
            return new BertWordPieceTokenizer(vocab, maxChars, prefix);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load MiniLM tokenizer", e);
        }
    }

    public Encoding encode(String text, int maxLength) {
        List<Integer> pieces = new ArrayList<>();
        pieces.add(CLS);
        for (String token : basicTokens(text == null ? "" : text)) {
            pieces.addAll(wordPiece(token));
        }
        int limit = Math.max(2, maxLength);
        if (pieces.size() > limit - 1) {
            pieces = new ArrayList<>(pieces.subList(0, limit - 1));
        }
        pieces.add(SEP);
        long[] ids = new long[pieces.size()];
        long[] mask = new long[pieces.size()];
        long[] types = new long[pieces.size()];
        for (int i = 0; i < pieces.size(); i++) {
            ids[i] = pieces.get(i);
            mask[i] = 1L;
        }
        return new Encoding(ids, mask, types);
    }

    List<String> basicTokens(String text) {
        String normalized = normalize(text);
        List<String> tokens = new ArrayList<>();
        for (String word : normalized.split("\\s+")) {
            if (word.isEmpty()) {
                continue;
            }
            tokens.addAll(splitPunctuation(word));
        }
        return tokens;
    }

    private String normalize(String text) {
        StringBuilder cleaned = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0 || cp == 0xfffd || isControl(cp)) {
                continue;
            }
            if (Character.isWhitespace(cp)) {
                cleaned.append(' ');
            } else if (isChinese(cp)) {
                cleaned.append(' ').appendCodePoint(cp).append(' ');
            } else {
                cleaned.appendCodePoint(cp);
            }
        }
        String lowered = cleaned.toString().toLowerCase(Locale.ROOT);
        String decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD);
        StringBuilder stripped = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); ) {
            int cp = decomposed.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.getType(cp) != Character.NON_SPACING_MARK) {
                stripped.appendCodePoint(cp);
            }
        }
        return stripped.toString();
    }

    private List<String> splitPunctuation(String word) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < word.length(); ) {
            int cp = word.codePointAt(i);
            i += Character.charCount(cp);
            if (isPunctuation(cp)) {
                if (!current.isEmpty()) {
                    parts.add(current.toString());
                    current.setLength(0);
                }
                parts.add(new String(Character.toChars(cp)));
            } else {
                current.appendCodePoint(cp);
            }
        }
        if (!current.isEmpty()) {
            parts.add(current.toString());
        }
        return parts;
    }

    private List<Integer> wordPiece(String token) {
        if (token.codePointCount(0, token.length()) > maxInputCharsPerWord) {
            return List.of(UNK);
        }
        List<Integer> ids = new ArrayList<>();
        int start = 0;
        while (start < token.length()) {
            int end = token.length();
            Integer found = null;
            String foundPiece = null;
            while (start < end) {
                String piece = token.substring(start, end);
                if (start > 0) {
                    piece = continuingPrefix + piece;
                }
                Integer id = vocab.get(piece);
                if (id != null) {
                    found = id;
                    foundPiece = piece;
                    break;
                }
                end = token.offsetByCodePoints(end, -1);
            }
            if (found == null) {
                return List.of(UNK);
            }
            ids.add(found);
            start += foundPiece.startsWith(continuingPrefix) && start > 0
                    ? foundPiece.length() - continuingPrefix.length()
                    : foundPiece.length();
        }
        return ids;
    }

    private static boolean isControl(int cp) {
        if (cp == '\t' || cp == '\n' || cp == '\r') {
            return false;
        }
        int type = Character.getType(cp);
        return type == Character.CONTROL || type == Character.FORMAT;
    }

    private static boolean isChinese(int cp) {
        return (cp >= 0x4E00 && cp <= 0x9FFF)
                || (cp >= 0x3400 && cp <= 0x4DBF)
                || (cp >= 0x20000 && cp <= 0x2A6DF)
                || (cp >= 0x2A700 && cp <= 0x2B73F)
                || (cp >= 0x2B740 && cp <= 0x2B81F)
                || (cp >= 0x2B820 && cp <= 0x2CEAF)
                || (cp >= 0xF900 && cp <= 0xFAFF)
                || (cp >= 0x2F800 && cp <= 0x2FA1F);
    }

    private static boolean isPunctuation(int cp) {
        if ((cp >= 33 && cp <= 47) || (cp >= 58 && cp <= 64) || (cp >= 91 && cp <= 96) || (cp >= 123 && cp <= 126)) {
            return true;
        }
        int type = Character.getType(cp);
        return type == Character.CONNECTOR_PUNCTUATION
                || type == Character.DASH_PUNCTUATION
                || type == Character.START_PUNCTUATION
                || type == Character.END_PUNCTUATION
                || type == Character.INITIAL_QUOTE_PUNCTUATION
                || type == Character.FINAL_QUOTE_PUNCTUATION
                || type == Character.OTHER_PUNCTUATION;
    }

    public record Encoding(long[] inputIds, long[] attentionMask, long[] tokenTypeIds) {}
}
