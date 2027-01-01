package io.oncalllens.e2e;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.ResourceLock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("security")
@Tag("http")
@ResourceLock("e2e-stack")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class KeycloakExtrasE2eTest {
    private E2eStack stack;

    @BeforeAll
    void start() {
        stack = E2eStack.get();
    }

    @AfterAll
    void stop() {
        // stack is shared
    }

    @Test
    void wrongAudienceIsRejected() throws Exception {
        assertEquals(401, callWithConfig("audience: other-app", stack.passwordToken("alex", "alex-e2e-pass")));
    }

    @Test
    void wrongIssuerIsRejected() throws Exception {
        assertEquals(401, callWithConfig("issuer: https://idp.example.test/realms/other",
                stack.passwordToken("alex", "alex-e2e-pass")));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        String token = shortLivedToken();
        Thread.sleep(10_000);
        assertEquals(401, callWithConfig("", token));
    }

    private int callWithConfig(String oidcOverride, String token) throws Exception {
        Path data = E2eSupport.work("oidc-" + System.nanoTime());
        int port = E2eSupport.freePort();
        String yaml = Files.readString(stack.httpConfig)
                .replace("port: " + stack.httpPort, "port: " + port)
                .replace(stack.httpData.toAbsolutePath().toString(), data.toAbsolutePath().toString());
        if (oidcOverride.startsWith("audience:")) {
            yaml = yaml.replace("audience: oncall-lens", oidcOverride);
        } else if (oidcOverride.startsWith("issuer:")) {
            yaml = yaml.replace("issuer: " + stack.keycloakIssuer(), oidcOverride);
        }
        Path config = E2eSupport.write(data, "http.yaml", yaml);
        Process server = McpSupport.startHttp(config, port);
        try {
            return HttpJson.status("POST", "http://127.0.0.1:" + port + "/mcp",
                    Map.of("Authorization", "Bearer " + token, "Content-Type", "application/json",
                            "Accept", "application/json, text/event-stream"),
                    "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-03-26\",\"capabilities\":{},\"clientInfo\":{\"name\":\"e2e\",\"version\":\"0\"}}}");
        } finally {
            McpSupport.stop(server);
        }
    }

    private String shortLivedToken() {
        String body = "grant_type=password&client_id=oncall-lens-short&username=alex&password=alex-e2e-pass";
        String json = HttpJson.post(stack.keycloakIssuer() + "/protocol/openid-connect/token",
                Map.of("Content-Type", "application/x-www-form-urlencoded", "Accept", "application/json"),
                body);
        int start = json.indexOf("\"access_token\"");
        int colon = json.indexOf(':', start);
        int firstQuote = json.indexOf('"', colon + 1);
        int secondQuote = json.indexOf('"', firstQuote + 1);
        return json.substring(firstQuote + 1, secondQuote);
    }
}
