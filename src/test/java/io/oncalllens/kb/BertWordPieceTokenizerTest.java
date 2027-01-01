package io.oncalllens.kb;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BertWordPieceTokenizerTest {
    @Test
    void encodesBertStyleTokens() {
        BertWordPieceTokenizer tokenizer = BertWordPieceTokenizer.loadDefault();
        assertEquals(List.of("hello", ",", "world", "!"), tokenizer.basicTokens("Hello, world!"));
        BertWordPieceTokenizer.Encoding encoding = tokenizer.encode("Hello, world!", 32);
        assertEquals(101, encoding.inputIds()[0]);
        assertEquals(7592, encoding.inputIds()[1]);
        assertEquals(102, encoding.inputIds()[encoding.inputIds().length - 1]);
        assertTrue(encoding.inputIds().length <= 32);
    }
}
