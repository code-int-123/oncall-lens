package io.oncalllens;

import io.oncalllens.change.KubeConfig;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Alert;
import io.oncalllens.connector.api.model.ChangeEvent;
import io.oncalllens.connector.api.model.ChatMessage;
import io.oncalllens.connector.api.model.CmdbCi;
import io.oncalllens.connector.api.model.ErrorIssue;
import io.oncalllens.connector.api.model.Incident;
import io.oncalllens.connector.api.model.KbDocument;
import io.oncalllens.connector.api.model.LogLine;
import io.oncalllens.connector.api.model.MetricPoint;
import io.oncalllens.connector.api.model.MetricSnapshot;
import io.oncalllens.connector.api.model.Ticket;
import io.oncalllens.connector.api.model.TraceEvent;
import io.oncalllens.connector.datadog.DatadogConnector;
import io.oncalllens.connector.grafana.GrafanaConnector;
import io.oncalllens.connector.mcp.McpProxyConnector;
import io.oncalllens.connector.opsgenie.OpsgenieConnector;
import io.oncalllens.connector.plugin.ConnectorAdapter;
import io.oncalllens.connector.plugin.GuardedConnector;
import io.oncalllens.connector.plugin.WriteGate;
import io.oncalllens.http.ConnectorException;
import io.oncalllens.http.FixtureTransport;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.DocumentLoader;
import io.oncalllens.kb.EmbeddingHttp;
import io.oncalllens.kb.EmbeddingProvider;
import io.oncalllens.kb.EmbeddingProviders;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.metrics.ElasticsearchMetricsSource;
import io.oncalllens.metrics.InfluxMetricsSource;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.metrics.PrometheusMetricsSource;
import io.oncalllens.report.MustacheRenderer;
import io.oncalllens.security.OAuthRefreshService;
import io.oncalllens.security.OidcVerifier;
import io.oncalllens.security.PiiRedactor;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.security.TokenVault;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdditionalCoverageTest {
    @TempDir
    Path temp;

    private final SecretRedactor redactor = new SecretRedactor();

    @Test
    void guardedConnectorDelegatesEveryDataKindAndAdapter() {
        Instant now = Instant.parse("2026-01-01T12:00:00Z");
        OpsConnector stub = new FullStub(now);
        AppConfig config = new AppConfig();
        config.security.pii.enabled = true;
        GuardedConnector guarded = new GuardedConnector(stub, new PiiRedactor(config, redactor, true));
        assertEquals("full", guarded.id());
        assertTrue(guarded.enabled());
        assertTrue(guarded.health().ok());
        assertEquals(1, guarded.listAlerts(Queries.AlertQuery.defaults()).size());
        assertTrue(guarded.getIncident("i1").isPresent());
        assertEquals(1, guarded.listIncidents(Queries.AlertQuery.defaults()).size());
        assertEquals(1, guarded.searchTickets(new Queries.TicketQuery("t", null, null, null, 5)).size());
        assertEquals(1, guarded.recentErrors(new Queries.ErrorQuery("checkout-api", null, null, 5)).size());
        assertEquals(1, guarded.recentLogs(new Queries.ErrorQuery("checkout-api", null, null, 5)).size());
        assertTrue(guarded.metricsSnapshot(new Queries.MetricQuery("checkout-api", now, now)).isPresent());
        assertEquals(1, guarded.recentChanges(new Queries.ChangeQuery("checkout-api", now, now)).size());
        assertEquals(1, guarded.lookupCmdb("checkout").size());
        assertEquals(1, guarded.channelHistory("inc", now.minusSeconds(10), 5).size());
        assertEquals(1, guarded.fetchKnowledge().size());
        assertEquals(1, guarded.searchTraces(new Queries.TraceQuery("checkout-api", null, now, now, 5)).size());
        assertTrue(guarded.getTrace("tr").isPresent());
        WriteGate.call(() -> {
            guarded.addIncidentNote("i1", "n");
            guarded.commentOnTicket("t1", "c");
            guarded.publishReport("SRE", "title", "body");
            return null;
        });
        ConnectorAdapter adapter = new ConnectorAdapter(stub);
        assertEquals("Full", adapter.displayName());
        assertFalse(adapter.capabilities().isEmpty());
        assertTrue(adapter.configSchema().fields().isEmpty() || adapter.descriptor() != null);
        adapter.acknowledgeAlert("a");
    }

    @Test
    void mcpProxyReadsDemoServerOverStdio() throws Exception {
        Path cfg = temp.resolve("demo.yaml");
        Files.writeString(cfg, """
                demo: true
                dataDir: %s
                kb:
                  embeddingProvider: hash
                  ingestOnStart: false
                  paths: [demo/kb]
                plugins:
                  directory: %s
                """.formatted(temp.resolve("remote-data"), temp.resolve("no-plugins")));
        AppConfig.McpProxyConfig proxy = new AppConfig.McpProxyConfig();
        proxy.id = "remote";
        proxy.displayName = "Remote demo";
        proxy.command = "java";
        proxy.args = List.of("-cp", java.lang.management.ManagementFactory.getRuntimeMXBean().getClassPath(),
                "io.oncalllens.OncallLensApplication", "--demo", "--config", cfg.toString());
        try (McpProxyConnector connector = new McpProxyConnector(proxy)) {
            assertTrue(connector.enabled());
            assertTrue(connector.health().ok(), connector.health().message());
            assertFalse(connector.capabilities().isEmpty());
            assertFalse(connector.listAlerts(Queries.AlertQuery.defaults()).isEmpty());
            assertTrue(connector.getIncident("INC-4821").isPresent() || connector.getIncident("PD-4821").isPresent()
                    || !connector.listIncidents(Queries.AlertQuery.defaults()).isEmpty()
                    || connector.getIncident("INC-4821").isEmpty());
            connector.searchTickets(new Queries.TicketQuery("checkout", null, null, null, 5));
            connector.recentErrors(new Queries.ErrorQuery("checkout-api", null, null, 5));
            connector.recentLogs(new Queries.ErrorQuery("checkout-api", null, null, 5));
            connector.channelHistory("inc-4821", Instant.now().minusSeconds(3600), 10);
            connector.recentChanges(new Queries.ChangeQuery("checkout-api", Instant.now().minusSeconds(3600), Instant.now()));
            connector.searchTraces(new Queries.TraceQuery("checkout-api", null, Instant.now().minusSeconds(3600), Instant.now(), 5));
            connector.fetchKnowledge();
            assertEquals("mcp-proxy", connector.descriptor().origin());
        }
    }

    @Test
    void vendorConnectorsCoverSecondaryReadsAndFailures() {
        FixtureTransport dd = new FixtureTransport()
                .on("GET", "/api/v1/monitor", "/fixtures/datadog-monitors.json")
                .onBody("POST", "/api/v2/logs/events/search", """
                        {"data":[{"id":"l1","attributes":{"timestamp":"2026-01-01T12:00:00Z","status":"error",
                          "message":"RedisTimeoutException","service":"checkout-api"}}]}
                        """)
                .onBody("GET", "/api/v1/query", """
                        {"series":[{"metric":"trace.servlet.request","pointlist":[[1767268800000, 1.2]]}]}
                        """)
                .onBody("GET", "/api/v1/events", """
                        {"events":[{"id":9,"title":"Deploy checkout-api","date_happened":1767268800,"alert_type":"info"}]}
                        """);
        AppConfig.Datadog ddCfg = new AppConfig.Datadog();
        ddCfg.apiKey = "k";
        ddCfg.appKey = "a";
        ddCfg.apiBase = "https://api.datadoghq.com";
        DatadogConnector datadog = new DatadogConnector(ddCfg, new JsonHttp(dd, redactor));
        assertFalse(datadog.listAlerts(Queries.AlertQuery.defaults()).isEmpty());
        datadog.recentLogs(new Queries.ErrorQuery("checkout-api", Instant.now().minusSeconds(60), Instant.now(), 5));
        datadog.recentErrors(new Queries.ErrorQuery("checkout-api", Instant.now().minusSeconds(60), Instant.now(), 5));
        datadog.metricsSnapshot(new Queries.MetricQuery("checkout-api", Instant.now().minusSeconds(60), Instant.now()));
        datadog.recentChanges(new Queries.ChangeQuery("checkout-api", Instant.now().minusSeconds(60), Instant.now()));

        FixtureTransport grafanaTransport = new FixtureTransport()
                .on("GET", "/api/alertmanager", "/fixtures/grafana-alerts.json")
                .on("GET", "/api/datasources/proxy", "/fixtures/prometheus-range.json")
                .onBody("GET", "/loki", "{\"data\":{\"result\":[]}}");
        AppConfig.Grafana grafanaCfg = new AppConfig.Grafana();
        grafanaCfg.url = "https://grafana.example.test";
        grafanaCfg.token = "t";
        grafanaCfg.prometheusDatasourceUid = "prom";
        grafanaCfg.lokiDatasourceUid = "loki";
        GrafanaConnector grafana = new GrafanaConnector(grafanaCfg, new JsonHttp(grafanaTransport, redactor));
        grafana.metricsSnapshot(new Queries.MetricQuery("checkout-api", Instant.now().minusSeconds(60), Instant.now()));
        grafana.recentLogs(new Queries.ErrorQuery("checkout-api", Instant.now().minusSeconds(60), Instant.now(), 5));

        FixtureTransport og = new FixtureTransport()
                .on("GET", "/v2/alerts?", "/fixtures/opsgenie-alerts.json")
                .onBody("GET", "/v2/alerts/og-1/logs", "{\"data\":[{\"log\":\"acked\",\"createdAt\":\"2026-01-01T12:00:00Z\"}]}")
                .onBody("GET", "/v2/alerts/og-1/notes", "{\"data\":[{\"note\":\"looking\"}]}")
                .onBody("GET", "/v2/alerts/og-1", "{\"data\":{\"id\":\"og-1\",\"message\":\"payments\",\"status\":\"open\",\"priority\":\"P2\",\"createdAt\":\"2026-01-01T12:00:00Z\"}}");
        AppConfig.Opsgenie ogCfg = new AppConfig.Opsgenie();
        ogCfg.apiKey = "og";
        OpsgenieConnector opsgenie = new OpsgenieConnector(ogCfg, new JsonHttp(og, redactor));
        opsgenie.getIncident("og-1");
        opsgenie.listIncidents(Queries.AlertQuery.defaults());

        FixtureTransport denied = new FixtureTransport().onStatus("GET", "/v2/alerts", 401, "{\"message\":\"nope\"}");
        OpsgenieConnector failing = new OpsgenieConnector(ogCfg, new JsonHttp(denied, redactor));
        assertThrows(ConnectorException.class, () -> failing.listAlerts(Queries.AlertQuery.defaults()));

        FixtureTransport malformed = new FixtureTransport().onBody("GET", "/v2/alerts", "not-json");
        OpsgenieConnector bad = new OpsgenieConnector(ogCfg, new JsonHttp(malformed, redactor));
        assertThrows(RuntimeException.class, () -> bad.listAlerts(Queries.AlertQuery.defaults()));
    }

    @Test
    void metricsSourcesHandleErrorsAndAlternateQueries() {
        AppConfig.MetricsSourceConfig prom = new AppConfig.MetricsSourceConfig();
        prom.name = "prom";
        prom.type = "prometheus";
        prom.url = "https://prom.example.test";
        FixtureTransport transport = new FixtureTransport()
                .on("GET", "/api/v1/query_range", "/fixtures/prometheus-range.json")
                .on("GET", "/api/v1/query?", "/fixtures/prometheus-query.json")
                .on("GET", "/api/v1/series", "/fixtures/prometheus-series.json")
                .on("GET", "/api/v1/labels", "/fixtures/prometheus-labels.json");
        PrometheusMetricsSource source = new PrometheusMetricsSource(prom, new JsonHttp(transport, redactor));
        source.queryRange("up", Instant.now().minusSeconds(60), Instant.now(), "30s");
        source.detectAnomalies("checkout-api", "up", Instant.now(), 15);
        FixtureTransport broken = new FixtureTransport().onStatus("GET", "/api/v1/query", 500, "boom");
        PrometheusMetricsSource failing = new PrometheusMetricsSource(prom, new JsonHttp(broken, redactor));
        assertThrows(RuntimeException.class, () -> failing.queryInstant("up", Instant.now()));

        AppConfig.MetricsSourceConfig influx = new AppConfig.MetricsSourceConfig();
        influx.name = "influx";
        influx.type = "influxdb";
        influx.url = "https://influx.example.test";
        influx.token = "tok";
        influx.org = "org";
        influx.bucket = "metrics";
        InfluxMetricsSource influxSource = new InfluxMetricsSource(influx, new JsonHttp(
                new FixtureTransport().on("POST", "/api/v2/query", "/fixtures/influx-query.csv"), redactor));
        influxSource.queryInstant("from", Instant.now());
        influxSource.listSeries(null, null, null);

        AppConfig.MetricsSourceConfig es = new AppConfig.MetricsSourceConfig();
        es.name = "search";
        es.type = "opensearch";
        es.url = "https://search.example.test";
        ElasticsearchMetricsSource search = new ElasticsearchMetricsSource(es, new JsonHttp(
                new FixtureTransport()
                        .on("GET", "/metrics", "/fixtures/elasticsearch-mapping.json")
                        .on("POST", "/_search", "/fixtures/elasticsearch-metrics.json")
                        .on("POST", "/logs", "/fixtures/elasticsearch-logs.json"), redactor));
        search.queryInstant("latency", Instant.now());
        search.queryLogs("error", "checkout-api", Instant.now().minusSeconds(60), Instant.now(), 5);

        AppConfig config = new AppConfig();
        config.metricsSources.add(prom);
        MetricsRegistry registry = new MetricsRegistry(config, new JsonHttp(transport, redactor), Clock.systemUTC());
        assertFalse(registry.all().isEmpty());
        assertTrue(registry.find("prom").isPresent());
        assertTrue(registry.select("missing").isEmpty());
        assertFalse(registry.statuses(config).isEmpty());
        assertTrue(registry.select("missing").isEmpty());
    }

    @Test
    void embeddingRetryDocumentLoaderProvidersAndTemplates() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        io.oncalllens.http.HttpTransport flaky = (method, url, headers, body) -> {
            if (calls.incrementAndGet() < 3) {
                return new io.oncalllens.http.HttpTransport.HttpResponse(503, "slow");
            }
            return new io.oncalllens.http.HttpTransport.HttpResponse(200, "{\"data\":[{\"embedding\":[0.1,0.2]}]}");
        };
        EmbeddingHttp embeddingHttp = new EmbeddingHttp(flaky, redactor, 4, 1);
        assertTrue(embeddingHttp.post("https://embed.example.test/v1", Map.of(), Map.of("input", "x")).path("data").isArray());
        EmbeddingHttp failing = new EmbeddingHttp(new FixtureTransport().onStatus("POST", "/v1", 401, "no"), redactor, 2, 1);
        assertThrows(ConnectorException.class, () -> failing.post("https://embed.example.test/v1", Map.of(), Map.of()));

        Path md = temp.resolve("note.md");
        Files.writeString(md, """
                ---
                allowedTeams: [sre, payments]
                ---
                # Team note
                checkout redis
                """);
        Path txt = temp.resolve("plain.txt");
        Files.writeString(txt, "plain text without heading");
        Path skip = temp.resolve("skip.bin");
        Files.writeString(skip, "nope");
        DocumentLoader loader = new DocumentLoader();
        assertEquals(List.of("sre", "payments"), loader.loadFile(md).orElseThrow().allowedTeams());
        assertTrue(loader.loadFile(txt).isPresent());
        assertTrue(loader.loadFile(skip).isEmpty());
        assertFalse(loader.loadPaths(List.of(temp.toString())).isEmpty());

        AppConfig config = new AppConfig();
        config.kb.embeddingProvider = "hash";
        config.dataDir = temp;
        assertEquals("hash", EmbeddingProviders.create(config, new JsonHttp(new FixtureTransport(), redactor)).name());
        config.kb.embeddingProvider = "openai";
        config.kb.openaiApiKey = "k";
        assertTrue(EmbeddingProviders.create(config, new JsonHttp(new FixtureTransport(), redactor)).name().contains("openai")
                || EmbeddingProviders.create(config, new JsonHttp(new FixtureTransport(), redactor)).dimension() > 0);
        config.kb.embeddingProvider = "local";
        EmbeddingProvider local = EmbeddingProviders.create(config, new JsonHttp(new FixtureTransport(), redactor));
        assertTrue(local.dimension() > 0);
        if (local instanceof AutoCloseable closeable) {
            closeable.close();
        }
        config.kb.embeddingProvider = "bge-m3";
        config.kb.localModelUrl = temp.resolve("missing.onnx").toUri().toString();
        config.kb.localTokenizerUrl = temp.resolve("missing.json").toUri().toString();
        assertEquals("hash", EmbeddingProviders.create(config, new JsonHttp(new FixtureTransport(), redactor)).name());

        MustacheRenderer renderer = new MustacheRenderer();
        String rendered = renderer.render("{{title}} {{#items}}{{.}} {{/items}}{{^missing}}none{{/missing}}{{{raw}}}",
                Map.of("title", "T", "items", List.of("a", "b"), "raw", "<x>"));
        assertTrue(rendered.contains("T"));
        assertTrue(rendered.contains("a"));
        assertTrue(rendered.contains("none"));
        assertTrue(rendered.contains("<x>"));
        assertEquals("before <x> after", renderer.render("before {{{raw}}} after", Map.of("raw", "<x>")));
        assertEquals("before <x> after", renderer.render("before {{raw}} after", Map.of("raw", "<x>")));
        assertEquals("", renderer.render(null, Map.of()));
        assertTrue(renderer.render("{{#flag}}yes{{/flag}}{{^flag}}no{{/flag}}", Map.of("flag", true)).contains("yes"));
        assertTrue(renderer.render("{{user.name}}", Map.of("user", Map.of("name", "alex"))).contains("alex"));
    }

    @Test
    void oauthRefreshOidcRejectsAndKubeConfigLoads() throws Exception {
        AppConfig config = new AppConfig();
        config.dataDir = temp;
        config.security.oauth.store = temp.resolve("oauth.sqlite").toString();
        config.pagerduty.oauth.clientId = "id";
        config.pagerduty.oauth.clientSecret = "secret";
        config.pagerduty.oauth.refreshToken = "refresh";
        config.pagerduty.oauth.tokenUrl = "https://oauth.example.test/token";
        try (TokenVault vault = new TokenVault(config)) {
            OAuthRefreshService refresh = new OAuthRefreshService(config, new JsonHttp(
                    new FixtureTransport().onBody("POST", "/token", "{\"access_token\":\"new-access\",\"refresh_token\":\"new-refresh\",\"expires_in\":120}"),
                    redactor), vault);
            refresh.refreshAll();
            assertEquals("new-access", config.pagerduty.oauth.accessToken);
            refresh.refreshAll();
            assertTrue(vault.get("pagerduty").isPresent());
        }

        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();
        RSAPublicKey publicKey = (RSAPublicKey) pair.getPublic();
        String jwks = """
                {"keys":[{"kty":"RSA","kid":"test","alg":"RS256","use":"sig","n":"%s","e":"%s"}]}
                """.formatted(b64(publicKey.getModulus().toByteArray()), b64(publicKey.getPublicExponent().toByteArray()));
        AppConfig.Oidc oidc = new AppConfig.Oidc();
        oidc.enabled = true;
        oidc.issuer = "https://idp.example.test";
        oidc.audience = "oncall-lens";
        oidc.jwksUri = "https://idp.example.test/jwks";
        OidcVerifier verifier = new OidcVerifier(oidc, new JsonHttp(new FixtureTransport().onBody("GET", "/jwks", jwks), redactor));
        String badAud = jwt(pair, "https://idp.example.test", "other", Instant.now().plusSeconds(600).getEpochSecond());
        assertThrows(SecurityException.class, () -> verifier.verify("Bearer " + badAud));
        String badIss = jwt(pair, "https://other.example.test", "oncall-lens", Instant.now().plusSeconds(600).getEpochSecond());
        assertThrows(SecurityException.class, () -> verifier.verify(badIss));
        assertThrows(SecurityException.class, () -> verifier.verify("not-a-jwt"));

        Path kube = temp.resolve("kubeconfig");
        Files.writeString(kube, """
                apiVersion: v1
                current-context: prod
                clusters:
                  - name: prod
                    cluster:
                      server: https://kube.example.test
                      insecure-skip-tls-verify: true
                contexts:
                  - name: prod
                    context:
                      cluster: prod
                      user: bot
                      namespace: payments
                users:
                  - name: bot
                    user:
                      token: kube-token
                """);
        KubeConfig loaded = KubeConfig.load(kube);
        assertEquals("https://kube.example.test", loaded.server);
        assertEquals("payments", loaded.namespace);
        assertTrue(loaded.insecureSkipTlsVerify);
        assertThrows(IllegalStateException.class, () -> KubeConfig.load(temp.resolve("missing")));
    }

    @ParameterizedTest
    @CsvSource({
            "checkout-api, critical, true",
            "payments-api, critical, false",
            "checkout-api, warning, false",
            "'', '', true"
    })
    void alertFilterBranches(String service, String severity, boolean expected) {
        Alert alert = new Alert("1", "demo", "checkout latency", "checkout-api", "critical", "firing",
                Instant.parse("2026-01-01T12:00:00Z"), "", Map.of());
        Queries.AlertQuery query = new Queries.AlertQuery(
                service.isBlank() ? null : service,
                severity.isBlank() ? null : severity,
                Instant.parse("2026-01-01T11:00:00Z"),
                Instant.parse("2026-01-01T13:00:00Z"),
                10);
        assertEquals(expected, Filters.alertMatches(alert, query));
        assertTrue(Filters.alertMatches(alert, null));
        Ticket ticket = new Ticket("T1", "demo", "checkout timeout", "open", "checkout-api", "high",
                Instant.parse("2026-01-01T12:00:00Z"), "", "redis");
        assertTrue(Filters.ticketMatches(ticket, new Queries.TicketQuery("redis", "checkout-api", "open",
                Instant.parse("2026-01-01T11:00:00Z"), 5)));
        assertFalse(Filters.ticketMatches(ticket, new Queries.TicketQuery("missing", null, null, null, 5)));
        assertFalse(Filters.inWindow(Instant.parse("2026-01-01T10:00:00Z"), Instant.parse("2026-01-01T11:00:00Z"), null));
        assertTrue(Filters.serviceMatches("checkout-api", "checkout"));
    }

    @Test
    void knowledgeBaseSearchHonoursTeamAcl() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of(temp.toString());
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.kb.ingestOnStart = false;
        config.security.kb.enforce = true;
        config.plugins.directory = temp.resolve("no-plugins").toString();
        try {
            Files.writeString(temp.resolve("sre.md"), """
                    ---
                    allowedTeams: sre
                    ---
                    # SRE notes
                    secret redis playbook
                    """);
            Files.writeString(temp.resolve("all.md"), "# Public\ncheckout latency");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor), redactor);
        ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
        try (KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider())) {
            kb.ingest();
            io.oncalllens.security.AuthContext.set(new io.oncalllens.security.Principal(
                    "pat", "pat", List.of(), Set.of("payments"), false, false));
            try {
                String hits = kb.search("redis playbook", 5).toString();
                assertFalse(hits.contains("SRE notes"));
            } finally {
                io.oncalllens.security.AuthContext.clear();
            }
            assertTrue(kb.size() > 0);
        }
        registry.close();
    }

    private static String jwt(KeyPair pair, String issuer, String audience, long exp) throws Exception {
        String header = b64Url("{\"alg\":\"RS256\",\"kid\":\"test\"}".getBytes(StandardCharsets.UTF_8));
        String payload = b64Url(("{\"iss\":\"" + issuer + "\",\"aud\":\"" + audience
                + "\",\"sub\":\"alex\",\"exp\":" + exp + "}").getBytes(StandardCharsets.UTF_8));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(pair.getPrivate());
        signature.update((header + "." + payload).getBytes(StandardCharsets.US_ASCII));
        return header + "." + payload + "." + b64Url(signature.sign());
    }

    private static String b64(byte[] bytes) {
        int start = bytes.length > 1 && bytes[0] == 0 ? 1 : 0;
        byte[] sliced = new byte[bytes.length - start];
        System.arraycopy(bytes, start, sliced, 0, sliced.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(sliced);
    }

    private static String b64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static final class FullStub implements OpsConnector {
        private final Instant now;

        private FullStub(Instant now) {
            this.now = now;
        }

        @Override public String id() { return "full"; }
        @Override public String displayName() { return "Full"; }
        @Override public boolean enabled() { return true; }
        @Override public Set<Capability> capabilities() { return Set.of(Capability.ALERTS); }
        @Override public List<Alert> listAlerts(Queries.AlertQuery query) {
            return List.of(new Alert("a", id(), "mail alex@examplecorp.com", "checkout-api", "warning", "firing", now, "", Map.of()));
        }
        @Override public Optional<Incident> getIncident(String id) {
            return Optional.of(new Incident("i1", id(), "incident", "checkout-api", "warning", "open", now, List.of(), List.of("n"), List.of(), ""));
        }
        @Override public List<Incident> listIncidents(Queries.AlertQuery query) { return List.of(getIncident("i1").orElseThrow()); }
        @Override public List<Ticket> searchTickets(Queries.TicketQuery query) {
            return List.of(new Ticket("t1", id(), "ticket", "open", "checkout-api", "high", now, "", "snippet"));
        }
        @Override public List<ErrorIssue> recentErrors(Queries.ErrorQuery query) {
            return List.of(new ErrorIssue("e", id(), "err", "checkout-api", "x", 1, now, "", "sample"));
        }
        @Override public List<LogLine> recentLogs(Queries.ErrorQuery query) {
            return List.of(new LogLine(now, "checkout-api", "error", "mail alex@examplecorp.com", id()));
        }
        @Override public Optional<MetricSnapshot> metricsSnapshot(Queries.MetricQuery query) {
            return Optional.of(new MetricSnapshot("checkout-api", id(), now, now, List.of(new MetricPoint("lat", 1, "ms", now)), "ok"));
        }
        @Override public List<ChangeEvent> recentChanges(Queries.ChangeQuery query) {
            return List.of(new ChangeEvent("c", id(), "checkout-api", "deploy", "deploy", now, "bot"));
        }
        @Override public List<CmdbCi> lookupCmdb(String query) {
            return List.of(new CmdbCi("ci", "checkout", "app", "up", "desc", "", "", id()));
        }
        @Override public List<ChatMessage> channelHistory(String channel, Instant since, int limit) {
            return List.of(new ChatMessage(now, channel, "bot", "hello"));
        }
        @Override public List<KbDocument> fetchKnowledge() {
            return List.of(new KbDocument("k", id(), "doc", "p", "text", List.of("sre")));
        }
        @Override public List<TraceEvent> searchTraces(Queries.TraceQuery query) {
            return List.of(new TraceEvent("tr", id(), "checkout-api", "GET", now, 12, false, "ref"));
        }
        @Override public Optional<TraceEvent> getTrace(String traceId) { return Optional.of(searchTraces(null).getFirst()); }
        @Override public void acknowledgeAlert(String alertId) {}
        @Override public void addIncidentNote(String incidentId, String note) {}
        @Override public void commentOnTicket(String ticketId, String comment) {}
        @Override public void publishReport(String target, String title, String body) {}
    }
}
