package io.oncalllens.http;

import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonHttpBranchTest {
    @Test
    void blankBodiesBrokenJsonAndRetryWaitsAreHandled() {
        FixtureTransport blank = new FixtureTransport().onBody("PUT", "/blank", "").onBody("PATCH", "/blank", "  ");
        JsonHttp http = new JsonHttp(blank, new SecretRedactor());
        assertTrue(http.put("https://vendor.example.test/blank", Map.of(), Map.of("a", 1)).isObject());
        assertTrue(http.patch("https://vendor.example.test/blank", Map.of(), null).isObject());
        FixtureTransport broken = new FixtureTransport().onBody("GET", "/broken", "{");
        JsonHttp brokenHttp = new JsonHttp(broken, new SecretRedactor());
        assertThrows(RuntimeException.class, () -> brokenHttp.get("https://vendor.example.test/broken", Map.of()));
        assertEquals("", JsonHttp.truncate(null));
        assertTrue(JsonHttp.retryable("POST", 429));
        assertFalse(JsonHttp.retryable("POST", 502));
        assertTrue(JsonHttp.retryable("GET", 504));
        assertEquals(0L, JsonHttp.retryWaitMs(new HttpTransport.HttpResponse(429, "", Map.of("Retry-After", "0")), 1));
        assertTrue(JsonHttp.retryWaitMs(new HttpTransport.HttpResponse(429, "", Map.of("Retry-After", "soon")), 2) > 0);
    }
}
