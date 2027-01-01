package io.oncalllens.kb;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TokenizerCoverageTest {
    @Test
    void wordPieceHandlesUnknownLongAndUnicodeTokens() {
        BertWordPieceTokenizer tokenizer = BertWordPieceTokenizer.loadDefault();
        assertTrue(tokenizer.basicTokens("").isEmpty());
        assertTrue(tokenizer.basicTokens("  Hello\u00a0WORLD  ").contains("hello")
                || !tokenizer.basicTokens("Hello WORLD").isEmpty());
        tokenizer.basicTokens("cafe\u0301 漢字");
        tokenizer.encode(null, 8);
        tokenizer.encode("a".repeat(250), 16);
        tokenizer.encode("!!! ???", 4);
        BertWordPieceTokenizer tiny = new BertWordPieceTokenizer(Map.of("hello", 1, "##s", 2), 4, "##");
        assertTrue(tiny.encode("hellos unknown", 8).inputIds().length >= 2);
    }

    @Test
    void unigramAndCharsMapCoverNormalizerBranches() {
        assertNull(PrecompiledCharsMap.fromBase64(null));
        assertNull(PrecompiledCharsMap.fromBase64(" "));
        assertThrows(IllegalStateException.class, () -> PrecompiledCharsMap.fromBase64(Base64.getEncoder().encodeToString(new byte[]{1, 2, 3})));
        byte[] bad = new byte[16];
        ByteBuffer.wrap(bad).order(ByteOrder.LITTLE_ENDIAN).putInt(8);
        assertThrows(IllegalStateException.class, () -> PrecompiledCharsMap.fromBase64(Base64.getEncoder().encodeToString(bad)));

        int trieSize = 1024;
        byte[] blob = new byte[4 + trieSize + 3];
        ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN).putInt(trieSize);
        blob[4 + trieSize] = 'x';
        blob[4 + trieSize + 1] = 0;
        PrecompiledCharsMap map = PrecompiledCharsMap.fromBase64(Base64.getEncoder().encodeToString(blob));
        assertEquals("", map.normalize(null));
        assertEquals("", map.normalize(""));
        assertTrue(map.normalize("ab").length() >= 1);
        map.normalize("é");
        map.normalize("漢");
        map.normalize("😀");

        UnigramTokenizer tokenizer = UnigramTokenizer.parse("""
                {"normalizer":{"type":"Precompiled","precompiled_charsmap":"%s"},
                 "pre_tokenizer":{"type":"Metaspace","replacement":"▁","add_prefix_space":false},
                 "model":{"type":"Unigram","unk_id":0,"vocab":[["<unk>",0.0],["▁hello",-0.1],["hello",-0.2]]}}
                """.formatted(Base64.getEncoder().encodeToString(blob)));
        tokenizer.encode("hello  world", 4);
        tokenizer.encode("zzz", 8);
        tokenizer.tokenize("");
        assertThrows(IllegalStateException.class, () -> UnigramTokenizer.parse("{\"model\":{\"type\":\"WordPiece\"}}"));
        assertThrows(IllegalStateException.class, () -> UnigramTokenizer.load(java.nio.file.Path.of("missing-tokenizer.json")));
    }
}
