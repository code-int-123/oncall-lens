package io.oncalllens;

import io.oncalllens.change.KubeConfig;
import io.oncalllens.config.AppConfig;
import io.oncalllens.config.ConfigLoader;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.demo.DemoConnector;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.HttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.security.SecretRedactor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BranchGapTest {
    @TempDir
    Path temp;

    @ParameterizedTest
    @CsvSource({
            "high,critical",
            "P1,critical",
            "medium,warning",
            "p3,warning",
            "low,info",
            "p5,info",
            "custom,custom"
    })
    void severityMappingKeepsUnknownLabels(String input, String expected) {
        assertEquals(expected, ConnectorSupport.severityFromUrgency(input));
        assertEquals("unknown", ConnectorSupport.severityFromUrgency(null));
    }

    @Test
    void linkAndUrlHelpersCoverVendorPaginationShapes() {
        var paging = Jsons.parse("{\"paging\":{\"next\":\"https://example.test/next\"}}");
        assertEquals("https://example.test/next", ConnectorSupport.nextLink(paging));
        assertEquals("/page2", ConnectorSupport.nextLink(Jsons.parse("{\"next_page\":\"/page2\"}")));
        assertEquals("/wiki", ConnectorSupport.nextLink(Jsons.parse("{\"_links\":{\"next\":\"/wiki\"}}")));
        assertEquals("/links", ConnectorSupport.nextLink(Jsons.parse("{\"links\":{\"next\":\"/links\"}}")));
        assertEquals("", ConnectorSupport.nextLink(null));
        assertEquals("https://api.example.test/v2", ConnectorSupport.nextFromLinkHeader(
                "<https://api.example.test/v1>; rel=\"prev\", <https://api.example.test/v2>; rel=\"next\""));
        assertEquals("", ConnectorSupport.nextFromLinkHeader("no-next"));
        assertEquals("https://host.test/a", ConnectorSupport.absoluteUrl("https://host.test/", "/a"));
        assertEquals("https://host.test/b", ConnectorSupport.absoluteUrl("https://host.test", "b"));
        assertEquals("https://other.test/x", ConnectorSupport.absoluteUrl("https://host.test", "https://other.test/x"));
        assertEquals("", ConnectorSupport.trimSlash(null));
        assertEquals("https://host.test", ConnectorSupport.trimSlash("https://host.test/"));
    }

    @Test
    void jsonHttpRetriesRetryAfterAndRejectsBadJson() {
        AtomicInteger calls = new AtomicInteger();
        HttpTransport transport = (method, url, headers, body) -> {
            int n = calls.incrementAndGet();
            if (n == 1) {
                return new HttpTransport.HttpResponse(429, "slow", Map.of("Retry-After", "0"));
            }
            if (url.contains("bad")) {
                return new HttpTransport.HttpResponse(200, "{", Map.of());
            }
            if (url.contains("empty")) {
                return new HttpTransport.HttpResponse(204, "", Map.of());
            }
            if (url.contains("fail")) {
                return new HttpTransport.HttpResponse(500, "x".repeat(500), Map.of());
            }
            return new HttpTransport.HttpResponse(200, "{\"ok\":true}", Map.of("retry-after", "Wed, 21 Oct 2015 07:28:00 GMT"));
        };
        JsonHttp http = new JsonHttp(transport, new SecretRedactor());
        assertTrue(http.get("https://example.test/retry", Map.of()).path("ok").asBoolean());
        assertEquals("{}", http.get("https://example.test/empty", Map.of()).toString());
        assertThrows(RuntimeException.class, () -> http.get("https://example.test/bad", Map.of()));
        RuntimeException failed = assertThrows(RuntimeException.class, () -> http.get("https://example.test/fail", Map.of()));
        assertTrue(failed.getMessage().contains("HTTP 500"));
        assertEquals("", JsonHttp.enc(null));
        assertTrue(JsonHttp.basic("a", "b").startsWith("Basic "));
    }

    @Test
    void demoConnectorHonoursFiltersAndWrites() {
        DemoConnector demo = new DemoConnector(Clock.fixed(Instant.parse("2026-06-01T12:00:00Z"), ZoneOffset.UTC));
        assertTrue(demo.getIncident(null).isEmpty());
        assertTrue(demo.getIncident("missing").isEmpty());
        assertTrue(demo.getIncident("4821").isPresent());
        assertTrue(demo.listIncidents(new Queries.AlertQuery("payments-api", null, null, null, 10)).isEmpty());
        assertFalse(demo.listAlerts(new Queries.AlertQuery(null, null, null, null, 1)).isEmpty());
        assertTrue(demo.metricsSnapshot(new Queries.MetricQuery("unknown-svc", null, null)).isEmpty());
        assertTrue(demo.metricsSnapshot(new Queries.MetricQuery("payments-api", null, null)).isPresent());
        assertTrue(demo.lookupCmdb(" ").isEmpty());
        assertFalse(demo.lookupCmdb("checkout").isEmpty());
        assertFalse(demo.channelHistory("#inc-4821", null, 0).isEmpty());
        assertTrue(demo.channelHistory("inc-4821", Instant.parse("2099-01-01T00:00:00Z"), 5).isEmpty());
        demo.acknowledgeAlert("PD-4821");
        assertEquals("acknowledged", demo.getIncident("INC-4821").orElseThrow().status());
        demo.addIncidentNote("INC-4821", "rolled back");
        assertTrue(demo.getIncident("INC-4821").orElseThrow().notes().contains("rolled back"));
    }

    @Test
    void kubeConfigReadsTokenNamespaceAndRejectsEmptyFile() throws Exception {
        Path ca = temp.resolve("ca.crt");
        Files.writeString(ca, "ca-bytes");
        Path kube = temp.resolve("config");
        Files.writeString(kube, """
                apiVersion: v1
                current-context: prod
                clusters:
                  - name: prod
                    cluster:
                      server: https://kube.example.test
                      certificate-authority: ca.crt
                      insecure-skip-tls-verify: true
                contexts:
                  - name: prod
                    context:
                      cluster: prod
                      user: prod
                users:
                  - name: prod
                    user:
                      token: kube-token
                """);
        KubeConfig loaded = KubeConfig.load(kube);
        assertEquals("https://kube.example.test", loaded.server);
        assertEquals("kube-token", loaded.token);
        assertEquals("default", loaded.namespace);
        assertTrue(loaded.insecureSkipTlsVerify);
        assertEquals("ca-bytes", new String(loaded.caCert));
        Path empty = temp.resolve("empty");
        Files.writeString(empty, "[]\n");
        assertThrows(IllegalStateException.class, () -> KubeConfig.load(empty));
        assertEquals(null, KubeConfig.inCluster());
    }

    @Test
    void configLoaderRejectsUnknownConnectorAndMissingSecret() throws Exception {
        Path unknown = temp.resolve("unknown.yaml");
        Files.writeString(unknown, "connectors: [not-a-connector]\n");
        IllegalStateException unknownError = assertThrows(IllegalStateException.class,
                () -> ConfigLoader.load(unknown, false, new SecretRedactor()));
        assertTrue(unknownError.getMessage().contains("Unknown connector"));

        Path missing = temp.resolve("missing.yaml");
        Files.writeString(missing, """
                pagerduty:
                  apiBase: https://api.pagerduty.example
                """);
        IllegalStateException secret = assertThrows(IllegalStateException.class,
                () -> ConfigLoader.load(missing, false, new SecretRedactor()));
        assertTrue(secret.getMessage().contains("pagerduty"));

        Path bad = temp.resolve("bad.yaml");
        Files.writeString(bad, ":\n  -");
        assertThrows(IllegalStateException.class, () -> ConfigLoader.load(bad, false, new SecretRedactor()));
    }

    @Test
    void fixtureTransportRecordsTheLastCall() {
        FixtureTransport transport = new FixtureTransport().onBody("GET", "/ok", "{\"ok\":true}");
        HttpTransport.HttpResponse response = transport.send("GET", "https://example.test/ok", Map.of("A", "b"), null);
        assertEquals(200, response.status());
        assertEquals("GET", transport.lastMethod());
        assertTrue(transport.lastUrl().contains("/ok"));
        assertEquals("b", transport.lastHeaders().get("A"));
        assertEquals(404, transport.send("POST", "https://example.test/missing", null, "{}").status());
    }
}
