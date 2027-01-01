package io.oncalllens.e2e;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("golden")
class GoldenReportNormalizerTest {
    @Test
    void pathsScoresAndSourceOrderDoNotDependOnTheCheckout() {
        Path root = Path.of("/tmp/x/oncall-lens");
        String raw = """
                {"path":"/tmp/x/oncall-lens/e2e/kb/checkout-api-latency.md","score":"0.492",\
                "sources":["zendesk","chat","pagerduty"],\
                "body":"{\\"path\\":\\"/home/runner/work/oncall-lens/oncall-lens/e2e/kb/sre-redis-notes.md\\",\\"score\\":\\"0.337\\",\\"sources\\":[\\"tempo\\",\\"chat\\"]}"}
                """;
        String normalised = GoldenReportNormalizer.normalise(raw, root);
        assertTrue(normalised.contains("e2e/kb/checkout-api-latency.md"), normalised);
        assertTrue(normalised.contains("e2e/kb/sre-redis-notes.md"), normalised);
        assertFalse(normalised.contains("/tmp/x/oncall-lens"), normalised);
        assertFalse(normalised.contains("/home/runner/work"), normalised);
        assertFalse(normalised.contains("0.492"), normalised);
        assertFalse(normalised.contains("0.337"), normalised);
        assertTrue(normalised.contains("<score>"), normalised);
        assertEquals(normalised, GoldenReportNormalizer.normalise(normalised, root));

        String otherRoot = raw.replace("/tmp/x/oncall-lens", "/agent/repos/tmp-4d04b4c80dd00b59");
        assertEquals(normalised, GoldenReportNormalizer.normalise(otherRoot, Path.of("/agent/repos/tmp-4d04b4c80dd00b59")));
    }
}
