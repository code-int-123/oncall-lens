package io.oncalllens.report;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.kb.HashEmbeddingProvider;
import io.oncalllens.kb.KnowledgeBase;
import io.oncalllens.mcp.McpToolFactory;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.tools.OpsFacade;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IncidentReportTest {
    @TempDir
    Path temp;

    @Test
    void demoReportMarksMissingFieldsUnknownAndRendersMarkdownAndJson() {
        OpsFacade facade = demoFacade();
        @SuppressWarnings("unchecked")
        Map<String, Object> markdown = facade.generateIncidentReport("INC-4821", "checkout-api", 120, "inc-4821", "markdown");
        String body = String.valueOf(markdown.get("body"));
        assertTrue(body.contains("checkout-api") || body.contains("INC-4821"));
        assertTrue(body.contains("unknown"));
        assertTrue(body.toLowerCase().contains("timeline"));
        assertTrue(body.toLowerCase().contains("suspected root cause"));
        assertTrue(body.contains("[alert]") || body.contains("[deploy]") || body.contains("[change]"));
        assertTrue(body.contains("[chat]") || body.contains("[error]") || body.contains("[metric_anomaly]"));
        assertTrue(body.contains("Resolved: unknown"));
        assertFalse(body.contains("{{"));
        assertFalse(body.toLowerCase().contains("confidence: 1"));

        @SuppressWarnings("unchecked")
        Map<String, Object> json = facade.generateIncidentReport("INC-4821", "checkout-api", 120, "inc-4821", "json");
        String jsonBody = String.valueOf(json.get("body"));
        assertTrue(jsonBody.contains("\"incidentId\""));
        assertTrue(jsonBody.contains("\"timeline\""));
        assertTrue(jsonBody.contains("\"suspectedRootCause\""));
        assertTrue(jsonBody.contains("unknown"));

        @SuppressWarnings("unchecked")
        Map<String, Object> byService = facade.generateIncidentReport(null, "checkout-api", 120, "inc-4821", "markdown");
        assertTrue(String.valueOf(byService.get("body")).contains("checkout-api"));

        AppConfig config = demoConfig();
        McpToolFactory factory = new McpToolFactory(facade, config, new SecretRedactor());
        List<String> names = factory.tools().stream().map(t -> t.tool().name()).toList();
        assertTrue(names.contains("generate_incident_report"));
        assertFalse(names.contains("publish_incident_report"));
    }

    @Test
    void generatedReportRedactsContactDetailsByDefault() {
        OpsFacade facade = demoFacade();
        @SuppressWarnings("unchecked")
        Map<String, Object> json = facade.generateIncidentReport("INC-4821", "checkout-api", 120, "inc-4821", "json");
        String body = String.valueOf(json.get("body"));
        String report = String.valueOf(json.get("report"));
        assertFalse(body.contains("alex@examplecorp.com"), body);
        assertFalse(body.contains("415-555-0142"), body);
        assertFalse(report.contains("alex@examplecorp.com"), report);
        assertFalse(report.contains("415-555-0142"), report);
        assertTrue(body.contains("[redacted-email]"), body);
        assertTrue(body.contains("[redacted-phone]"), body);

        AppConfig open = demoConfig();
        open.security.pii.enabled = false;
        OpsFacade raw = demoFacade(open);
        @SuppressWarnings("unchecked")
        Map<String, Object> unredacted = raw.generateIncidentReport("INC-4821", "checkout-api", 120, "inc-4821", "json");
        String rawBody = String.valueOf(unredacted.get("body"));
        assertTrue(rawBody.contains("alex@examplecorp.com"), rawBody);
        assertTrue(rawBody.contains("415-555-0142"), rawBody);
    }

    @Test
    void customTemplateDirectoryOverridesFormat() throws Exception {
        Path templates = temp.resolve("templates");
        Files.createDirectories(templates);
        Files.writeString(templates.resolve("brief.md"), "BRIEF {{incidentId}} {{severity}} {{resolvedAt}}");
        AppConfig config = demoConfig();
        config.report.templatesDir = templates.toString();
        OpsFacade facade = demoFacade(config);
        @SuppressWarnings("unchecked")
        Map<String, Object> rendered = facade.generateIncidentReport("INC-4821", "checkout-api", 90, "inc-4821", "brief.md");
        assertEquals("BRIEF INC-4821 critical unknown", rendered.get("body"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> facade.generateIncidentReport("INC-4821", "checkout-api", 90, "inc-4821", "../secret.md"));
    }

    @Test
    void mustacheRendersListsAndInvertedSections() {
        MustacheRenderer renderer = new MustacheRenderer();
        String out = renderer.render("{{#items}}- {{.}}\n{{/items}}{{^missing}}none{{/missing}}",
                Map.of("items", List.of("a", "b")));
        assertTrue(out.contains("- a"));
        assertTrue(out.contains("none"));
    }

    private OpsFacade demoFacade() {
        return demoFacade(demoConfig());
    }

    private OpsFacade demoFacade(AppConfig config) {
        SecretRedactor redactor = new SecretRedactor();
        JsonHttp http = new JsonHttp(new JdkHttpTransport(redactor), redactor);
        ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC());
        KnowledgeBase kb = new KnowledgeBase(config, registry, new HashEmbeddingProvider());
        kb.ingest();
        return new OpsFacade(config, registry, kb, new MetricsRegistry(config, http, Clock.systemUTC()));
    }

    private AppConfig demoConfig() {
        AppConfig config = new AppConfig();
        config.demo = true;
        config.dataDir = temp;
        config.kb.paths = List.of("demo/kb");
        config.kb.store = temp.resolve("kb.sqlite").toString();
        config.kb.embeddingProvider = "hash";
        config.kb.includeConfluence = false;
        return config;
    }
}
