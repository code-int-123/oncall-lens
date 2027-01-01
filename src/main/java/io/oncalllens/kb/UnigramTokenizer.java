package io.oncalllens.kb;

import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * HuggingFace Unigram tokenizer for multilingual-e5 and bge-m3 tokenizer.json files.
 */
public final class UnigramTokenizer {
    private final Map<String, Integer> ids = new HashMap<>();
    private final Map<String, Double> scores = new HashMap<>();
    private final int unkId;
    private final int clsId;
    private final int sepId;
    private final int maxPieceChars;
    private final double unkScore;
    private final PrecompiledCharsMap charsMap;
    private final boolean addPrefixSpace;
    private final String replacement;

    public UnigramTokenizer(Map<String, Integer> ids, Map<String, Double> scores, int unkId, int clsId, int sepId,
                            PrecompiledCharsMap charsMap, boolean addPrefixSpace, String replacement) {
        this.ids.putAll(ids);
        this.scores.putAll(scores);
        this.unkId = unkId;
        this.clsId = clsId;
        this.sepId = sepId;
        this.charsMap = charsMap;
        this.addPrefixSpace = addPrefixSpace;
        this.replacement = replacement == null || replacement.isBlank() ? "▁" : replacement;
        int max = 1;
        double min = 0;
        for (Map.Entry<String, Double> entry : scores.entrySet()) {
            max = Math.max(max, entry.getKey().length());
            min = Math.min(min, entry.getValue());
        }
        this.maxPieceChars = max;
        this.unkScore = min - 10.0;
    }

    public static UnigramTokenizer load(Path tokenizerJson) {
        try {
            return parse(Files.readString(tokenizerJson, StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load tokenizer " + tokenizerJson, e);
        }
    }

    public static UnigramTokenizer parse(String json) {
        JsonNode root = Jsons.parse(json);
        JsonNode model = root.path("model");
        if (!"Unigram".equalsIgnoreCase(model.path("type").asString(""))) {
            throw new IllegalStateException("Expected a Unigram tokenizer.json");
        }
        Map<String, Integer> ids = new HashMap<>();
        Map<String, Double> scores = new HashMap<>();
        int index = 0;
        for (JsonNode row : model.path("vocab")) {
            String piece = row.get(0).asString("");
            double score = row.get(1).asDouble(0);
            ids.put(piece, index);
            scores.put(piece, score);
            index++;
        }
        int unk = model.path("unk_id").asInt(ids.getOrDefault("<unk>", 0));
        int cls = ids.getOrDefault("<s>", 0);
        int sep = ids.getOrDefault("</s>", 2);
        PrecompiledCharsMap charsMap = null;
        JsonNode normalizer = root.path("normalizer");
        if ("Sequence".equals(normalizer.path("type").asString(""))) {
            for (JsonNode item : normalizer.path("normalizers")) {
                if ("Precompiled".equals(item.path("type").asString(""))) {
                    charsMap = PrecompiledCharsMap.fromBase64(item.path("precompiled_charsmap").asString(""));
                }
            }
        } else if ("Precompiled".equals(normalizer.path("type").asString(""))) {
            charsMap = PrecompiledCharsMap.fromBase64(normalizer.path("precompiled_charsmap").asString(""));
        }
        JsonNode pre = root.path("pre_tokenizer");
        boolean prefix = pre.path("add_prefix_space").asBoolean(true);
        String replacement = pre.path("replacement").asString("▁");
        return new UnigramTokenizer(ids, scores, unk, cls, sep, charsMap, prefix, replacement);
    }

    public BertWordPieceTokenizer.Encoding encode(String text, int maxLength) {
        List<Integer> pieces = new ArrayList<>();
        pieces.add(clsId);
        for (String piece : tokenize(text == null ? "" : text)) {
            pieces.add(ids.getOrDefault(piece, unkId));
        }
        int limit = Math.max(2, maxLength);
        if (pieces.size() > limit - 1) {
            pieces = new ArrayList<>(pieces.subList(0, limit - 1));
        }
        pieces.add(sepId);
        long[] idsOut = new long[pieces.size()];
        long[] mask = new long[pieces.size()];
        long[] types = new long[pieces.size()];
        for (int i = 0; i < pieces.size(); i++) {
            idsOut[i] = pieces.get(i);
            mask[i] = 1L;
        }
        return new BertWordPieceTokenizer.Encoding(idsOut, mask, types);
    }

    List<String> tokenize(String text) {
        String normalized = charsMap == null ? text : charsMap.normalize(text);
        normalized = normalized.replaceAll(" {2,}", " ").trim();
        String metaspace = normalized.replace(' ', replacement.charAt(0));
        if (addPrefixSpace && !metaspace.startsWith(replacement)) {
            metaspace = replacement + metaspace;
        }
        return viterbi(metaspace);
    }

    private List<String> viterbi(String text) {
        int n = text.length();
        double[] best = new double[n + 1];
        int[] prev = new int[n + 1];
        String[] chosen = new String[n + 1];
        for (int i = 1; i <= n; i++) {
            best[i] = Double.NEGATIVE_INFINITY;
            prev[i] = -1;
        }
        for (int i = 0; i < n; i++) {
            if (best[i] == Double.NEGATIVE_INFINITY) {
                continue;
            }
            boolean matched = false;
            int max = Math.min(n, i + maxPieceChars);
            for (int j = i + 1; j <= max; j++) {
                String piece = text.substring(i, j);
                Double score = scores.get(piece);
                if (score == null) {
                    continue;
                }
                matched = true;
                double cand = best[i] + score;
                if (cand > best[j]) {
                    best[j] = cand;
                    prev[j] = i;
                    chosen[j] = piece;
                }
            }
            if (!matched) {
                int next = text.offsetByCodePoints(i, 1);
                double cand = best[i] + unkScore;
                if (cand > best[next]) {
                    best[next] = cand;
                    prev[next] = i;
                    chosen[next] = text.substring(i, next);
                }
            }
        }
        List<String> pieces = new ArrayList<>();
        int cursor = n;
        while (cursor > 0 && prev[cursor] >= 0) {
            pieces.add(chosen[cursor]);
            cursor = prev[cursor];
        }
        List<String> ordered = new ArrayList<>();
        for (int i = pieces.size() - 1; i >= 0; i--) {
            ordered.add(pieces.get(i));
        }
        return ordered;
    }
}
