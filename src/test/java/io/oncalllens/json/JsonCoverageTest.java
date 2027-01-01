package io.oncalllens.json;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonCoverageTest {
    @Test
    void jsonsCoversBlankParseTextArrayAndMap() {
        assertTrue(Jsons.parse(null).isObject());
        assertTrue(Jsons.parse("").isObject());
        assertTrue(Jsons.parse("   ").isObject());
        JsonNode root = Jsons.parse("{\"name\":\"checkout-api\",\"empty\":\"\",\"nil\":null,\"items\":[1,2]}");
        assertEquals("checkout-api", Jsons.text(root, "name"));
        assertEquals("", Jsons.text(null, "name"));
        assertEquals("", Jsons.text(root, "missing"));
        assertEquals("", Jsons.text(root, "nil"));
        assertEquals("fallback", Jsons.text(root, "empty", "fallback"));
        assertEquals("checkout-api", Jsons.text(root, "name", "fallback"));
        assertTrue(Jsons.array(null, "items").isEmpty());
        assertEquals(2, Jsons.array(root, "items").size());
        assertEquals(2, Jsons.array(root.get("items"), null).size());
        assertTrue(Jsons.array(root, "name").isEmpty());
        assertTrue(Jsons.array(root, "missing").isEmpty());
        assertEquals("{\"service\":\"checkout-api\"}", Jsons.stringify(Map.of("service", "checkout-api")));
        assertTrue(Jsons.pretty(Map.of("service", "checkout-api")).contains("\n"));
        assertEquals(Map.of("a", 1, "b", "two"), Jsons.map("a", 1, "b", "two"));
    }

    @Test
    void jsonPathCoversNormalizeIndexesAndMissingNodes() {
        JsonNode root = Jsons.parse("{\"items\":[{\"id\":\"a\"},{\"id\":\"b\"}],\"n\":1,\"nil\":null}");
        assertEquals("a", JsonPath.text(root, ".items[0].id"));
        assertEquals("1", JsonPath.text(root, "$n"));
        assertEquals(root.toString(), JsonPath.text(root, null));
        assertEquals(root.toString(), JsonPath.text(root, "  "));
        assertEquals(root.toString(), JsonPath.text(root, "$"));
        assertTrue(JsonPath.readAll(Jsons.parse("null"), "$.id").isEmpty());
        assertTrue(JsonPath.readAll(root, "$.nil.id").isEmpty());
        assertTrue(JsonPath.readAll(root, "$.items[0").isEmpty());
        assertTrue(JsonPath.readAll(root, "$.n[*]").isEmpty());
        assertTrue(JsonPath.readAll(root, "$.n[0]").isEmpty());
        assertTrue(JsonPath.readAll(root, "$.items[-1]").isEmpty());
        assertTrue(JsonPath.readAll(root, "items..id").isEmpty());
        List<JsonNode> ids = JsonPath.readAll(root, "$.items[*].id");
        assertEquals(2, ids.size());
        assertEquals("{\"id\":\"a\"}", JsonPath.text(root, "$.items[0]"));
        assertEquals("", JsonPath.text(root, "$.nil"));
    }
}
