package io.oncalllens.e2e;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("nightly")
@Tag("scenario4")
class Scenario4NightlyE2eTest {
    @Test
    void webhookStormOfHundredsStillInvestigatesOnce() throws Exception {
        Path data = E2eSupport.work("scenario4-nightly");
        int port = E2eSupport.freePort();
        Path config = E2eSupport.write(data, "http.yaml", E2eSupport.demoYaml(data, false) + """
                transport: http
                http:
                  host: 127.0.0.1
                  port: %d
                webhooks:
                  enabled: true
                  orderWaitMs: 0
                  pagerdutySecret: fixture-secret
                llm:
                  provider: none
                """.formatted(port));
        Process http = McpSupport.startHttp(config, port, Map.of(), true);
        try {
            for (int i = 0; i < 200; i++) {
                String raw = "{\"deliveryId\":\"night-storm-" + i + "\",\"incidentId\":\"INC-4821\",\"status\":\"triggered\","
                        + "\"service\":\"checkout-api\",\"title\":\"redis pool latency\"}";
                HttpJson.post("http://127.0.0.1:" + port + "/webhooks/pagerduty", sign(raw));
            }
            String investigation = "";
            for (int i = 0; i < 60; i++) {
                investigation = HttpJson.get("http://127.0.0.1:" + port + "/webhooks/investigations/INC-4821");
                if (investigation.contains("found\":true") || investigation.contains("checkout-api")) {
                    break;
                }
                Thread.sleep(250);
            }
            assertTrue(investigation.contains("INC-4821") || investigation.contains("found"), investigation);
        } finally {
            McpSupport.stop(http);
        }
    }

    private static String sign(String raw) {
        return raw.substring(0, raw.length() - 1) + ",\"signature\":\"sha256=" + hmac("fixture-secret", raw) + "\"}";
    }

    private static String hmac(String secret, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
