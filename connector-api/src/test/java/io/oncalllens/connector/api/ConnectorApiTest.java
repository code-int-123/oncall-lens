package io.oncalllens.connector.api;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConnectorApiTest {
    @Test
    void acceptsSameMajorAndRejectsOtherMajors() {
        assertTrue(ConnectorApi.compatible("1.0.0"));
        assertTrue(ConnectorApi.compatible("1.4.2"));
        assertTrue(ConnectorApi.compatible("1"));
        assertFalse(ConnectorApi.compatible("2.0.0"));
        assertFalse(ConnectorApi.compatible("0.9.0"));
        assertFalse(ConnectorApi.compatible("nope"));
        assertFalse(ConnectorApi.compatible(""));
        ConnectorApi.requireCompatible("sample", "1.0.0");
        assertThrows(IncompatibleConnectorException.class, () -> ConnectorApi.requireCompatible("sample", "2.0.0"));
    }

    @Test
    void validatesConfigSchemaWithoutEchoingSecrets() {
        ConfigSchema schema = ConfigSchema.of(
                ConfigField.secret("token", "API token"),
                new ConfigField("baseUrl", "url", true, false, "Base URL", null),
                new ConfigField("limit", "integer", false, false, "Page size", "50"),
                new ConfigField("enabled", "boolean", false, false, "Toggle", "true")
        );
        List<String> missing = schema.validate(Map.of());
        assertTrue(missing.stream().anyMatch(e -> e.contains("token")));
        assertTrue(missing.stream().anyMatch(e -> e.contains("baseUrl")));
        assertTrue(schema.validate(Map.of(
                "token", "super-secret",
                "baseUrl", "https://example.test",
                "limit", "10",
                "enabled", "yes"
        )).isEmpty());
        List<String> bad = schema.validate(Map.of(
                "token", "x",
                "baseUrl", "ftp://example.test",
                "limit", "nope",
                "enabled", "maybe"
        ));
        assertEquals(3, bad.size());
        assertTrue(bad.stream().noneMatch(e -> e.contains("super-secret")));
    }

    @Test
    void collectsPagesUntilCap() {
        AtomicInteger loads = new AtomicInteger();
        List<Integer> items = Pages.collect((cursor, index) -> {
            loads.incrementAndGet();
            int start = index * 2;
            return Page.more(List.of(start, start + 1), Pages.nextPageCursor(index + 1));
        }, 5, 3);
        assertEquals(List.of(0, 1, 2), items);
        assertEquals(2, loads.get());
        assertEquals(2, Pages.pageNumber("2", 1));
        assertEquals(1, Pages.pageNumber("bad", 1));
    }

    @Test
    void rateLimiterAllowsBurstThenBlocks() {
        RateLimiter limiter = new RateLimiter(1000, 2);
        assertTrue(limiter.tryAcquire());
        assertTrue(limiter.tryAcquire());
        assertFalse(limiter.tryAcquire());
        RateLimiter.unlimited().acquire();
        Health ok = Health.ok("ready");
        assertTrue(ok.ok());
        assertFalse(Health.down("no").ok());
        assertEquals("degraded", Health.degraded("slow").status());
    }
}
