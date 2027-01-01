package io.oncalllens.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Isolated
class ConfigEnvCoverageTest {
    @AfterEach
    void restore() {
        ConfigLoader.environment = System::getenv;
    }

    @Test
    void environmentOverlaysReplaceConnectorMetricAndSecuritySettings() {
        Map<String, String> env = new HashMap<>();
        env.put("ONCALL_LENS_WRITES_ENABLED", "true");
        env.put("ONCALL_LENS_TRANSPORT", "http");
        env.put("ONCALL_LENS_HTTP_HOST", "127.0.0.1");
        env.put("ONCALL_LENS_HTTP_PORT", "19090");
        env.put("ONCALL_LENS_DATA_DIR", "/tmp/oncall-env");
        env.put("ONCALL_LENS_PLUGINS_DIR", "/tmp/plugins");
        env.put("PAGERDUTY_API_TOKEN", "pd");
        env.put("OPSGENIE_API_KEY", "og");
        env.put("SENTRY_AUTH_TOKEN", "sentry");
        env.put("SENTRY_ORG", "lumencart");
        env.put("GRAFANA_URL", "https://grafana.example");
        env.put("GRAFANA_TOKEN", "graf");
        env.put("GRAFANA_PROMETHEUS_UID", "prom");
        env.put("GRAFANA_LOKI_UID", "loki");
        env.put("DATADOG_API_KEY", "dd");
        env.put("DATADOG_APP_KEY", "dd-app");
        env.put("DATADOG_SITE", "datadoghq.eu");
        env.put("JIRA_BASE_URL", "https://jira.example");
        env.put("JIRA_EMAIL", "a@example.test");
        env.put("JIRA_API_TOKEN", "jira");
        env.put("ZENDESK_SUBDOMAIN", "lumencart");
        env.put("ZENDESK_EMAIL", "z@example.test");
        env.put("ZENDESK_API_TOKEN", "zen");
        env.put("SLACK_BOT_TOKEN", "slack");
        env.put("CONFLUENCE_BASE_URL", "https://wiki.example");
        env.put("CONFLUENCE_EMAIL", "c@example.test");
        env.put("CONFLUENCE_API_TOKEN", "conf");
        env.put("CONFLUENCE_SPACE_KEY", "SRE");
        env.put("ONCALL_LENS_EMBEDDING_PROVIDER", "hash");
        env.put("OPENAI_API_KEY", "oa");
        env.put("OPENAI_BASE_URL", "https://openai.example");
        env.put("OPENAI_EMBEDDING_MODEL", "text-embedding");
        env.put("ONCALL_LENS_EMBEDDING_CACHE_DIR", "/tmp/emb");
        env.put("ONCALL_LENS_LOCAL_MODEL_URL", "file:///model.onnx");
        env.put("ONCALL_LENS_LOCAL_TOKENIZER_URL", "file:///tokenizer.json");
        env.put("AZURE_OPENAI_ENDPOINT", "https://azure.example");
        env.put("AZURE_OPENAI_API_KEY", "az");
        env.put("AZURE_OPENAI_DEPLOYMENT", "embed");
        env.put("AZURE_OPENAI_API_VERSION", "2024-01-01");
        env.put("AZURE_OPENAI_ENTRA_TOKEN", "entra");
        env.put("AWS_REGION", "us-west-2");
        env.put("AWS_ACCESS_KEY_ID", "ak");
        env.put("AWS_SECRET_ACCESS_KEY", "sk");
        env.put("AWS_SESSION_TOKEN", "st");
        env.put("CLOUDTRAIL_ACCESS_KEY", "ct-ak");
        env.put("CLOUDTRAIL_SECRET_KEY", "ct-sk");
        env.put("BEDROCK_EMBEDDING_MODEL", "titan");
        env.put("GEMINI_API_KEY", "gem");
        env.put("GEMINI_EMBEDDING_MODEL", "gemini-embed");
        env.put("VERTEX_PROJECT", "proj");
        env.put("VERTEX_LOCATION", "us-central1");
        env.put("VERTEX_ACCESS_TOKEN", "vx");
        env.put("VERTEX_EMBEDDING_MODEL", "gecko");
        env.put("COHERE_API_KEY", "co");
        env.put("COHERE_EMBEDDING_MODEL", "cohere-embed");
        env.put("VOYAGE_API_KEY", "vo");
        env.put("VOYAGE_EMBEDDING_MODEL", "voyage");
        env.put("MISTRAL_API_KEY", "mi");
        env.put("MISTRAL_EMBEDDING_MODEL", "mistral-embed");
        env.put("JINA_API_KEY", "ji");
        env.put("JINA_EMBEDDING_MODEL", "jina-embed");
        env.put("OLLAMA_URL", "http://ollama:11434");
        env.put("OLLAMA_EMBEDDING_MODEL", "all-minilm");
        env.put("ONCALL_LENS_KB_STORE", "kb.sqlite");
        env.put("ONCALL_LENS_KB_STORAGE", "postgres");
        env.put("ONCALL_LENS_POSTGRES_URL", "jdbc:postgresql://localhost/oncall");
        env.put("ONCALL_LENS_POSTGRES_USER", "oncall");
        env.put("ONCALL_LENS_POSTGRES_PASSWORD", "secret");
        env.put("SERVICENOW_URL", "https://snow.example");
        env.put("SERVICENOW_INSTANCE", "lumencart");
        env.put("SERVICENOW_TOKEN", "snow");
        env.put("SERVICENOW_USER", "snow-user");
        env.put("SERVICENOW_PASSWORD", "snow-pass");
        env.put("ONCALL_LENS_REPORT_TEMPLATES_DIR", "/tmp/templates");
        env.put("KUBECONFIG", "/tmp/kube");
        env.put("KUBERNETES_SERVER", "https://kube.example");
        env.put("KUBERNETES_TOKEN", "kube");
        env.put("KUBERNETES_NAMESPACE", "checkout");
        env.put("GITHUB_TOKEN", "gh");
        env.put("GITHUB_OWNER", "lumencart");
        env.put("GITHUB_REPO", "checkout");
        env.put("GITHUB_API_BASE", "https://github.example");
        env.put("ARGOCD_URL", "https://argo.example");
        env.put("ARGOCD_TOKEN", "argo");
        env.put("CLOUDTRAIL_REGION", "eu-west-1");
        env.put("AZURE_SUBSCRIPTION_ID", "sub");
        env.put("AZURE_ACCESS_TOKEN", "azure");
        env.put("TEMPO_URL", "https://tempo.example");
        env.put("TEMPO_TOKEN", "tempo");
        env.put("TEMPO_TENANT", "tenant");
        env.put("JAEGER_URL", "https://jaeger.example");
        env.put("JAEGER_TOKEN", "jaeger");
        env.put("ONCALL_LENS_OIDC_ISSUER", "https://idp.example");
        env.put("ONCALL_LENS_OIDC_AUDIENCE", "oncall-lens");
        env.put("ONCALL_LENS_OIDC_JWKS_URI", "https://idp.example/jwks");
        env.put("ONCALL_LENS_TOKEN_KEY", "token-key");
        env.put("ONCALL_LENS_AUDIT_JSONL", "/tmp/audit.jsonl");
        env.put("ONCALL_LENS_OIDC_ENABLED", "yes");
        env.put("PROMETHEUS_URL", "https://prom.example");
        env.put("PROMETHEUS_TOKEN", "prom");
        env.put("INFLUX_URL", "https://influx.example");
        env.put("INFLUX_TOKEN", "influx");
        env.put("INFLUX_ORG", "lumencart");
        env.put("INFLUX_BUCKET", "metrics");
        env.put("INFLUX_VERSION", "2");
        env.put("ONCALL_LENS_LLM_PROVIDER", "grok");
        env.put("ONCALL_LENS_LLM_MODEL", "grok-5");
        env.put("ONCALL_LENS_LLM_API_KEY", "llm-key");
        env.put("ONCALL_LENS_LLM_BASE_URL", "https://api.x.ai/v1");
        env.put("XAI_API_KEY", "xai-key");
        env.put("ONCALL_LENS_WEBHOOK_PAGERDUTY_SECRET", "pd-hook");
        env.put("ONCALL_LENS_WEBHOOK_OPSGENIE_SECRET", "og-hook");
        env.put("ONCALL_LENS_WEBHOOK_ALERTMANAGER_SECRET", "am-hook");
        env.put("ONCALL_LENS_WEBHOOK_GRAFANA_SECRET", "gf-hook");
        env.put("ONCALL_LENS_WEBHOOK_DATADOG_SECRET", "dd-hook");
        ConfigLoader.environment = env::get;

        AppConfig config = new AppConfig();
        ConfigLoader.applyEnv(config);

        assertTrue(config.writesEnabled);
        assertEquals("http", config.transport);
        assertEquals(19090, config.httpPort);
        assertEquals("pd", config.pagerduty.apiToken);
        assertEquals("loki", config.grafana.lokiDatasourceUid);
        assertEquals("hash", config.kb.embeddingProvider);
        assertEquals("postgres", config.kb.storage);
        assertEquals("ct-ak", config.cloudtrail.accessKey);
        assertEquals("ak", config.kb.bedrock.accessKey);
        assertEquals("https://idp.example", config.security.oidc.issuer);
        assertTrue(config.security.oidc.enabled);
        assertTrue(config.metricsSources.stream().anyMatch(source -> "prometheus".equals(source.name)));
        assertTrue(config.metricsSources.stream().anyMatch(source -> "influxdb".equals(source.name)));
        assertEquals("checkout", config.kubernetes.namespace);
        assertEquals("/tmp/templates", config.report.templatesDir);
        assertEquals("grok", config.llm.provider);
        assertEquals("grok-5", config.llm.model);
        assertEquals("llm-key", config.llm.apiKey);
        assertEquals("pd-hook", config.webhooks.pagerdutySecret);
        assertEquals("dd-hook", config.webhooks.datadogSecret);
    }

    @Test
    void missingConfigPathFallsBackToOncallLensConfigEnvironment(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp)
            throws Exception {
        java.nio.file.Path yaml = temp.resolve("from-env.yaml");
        java.nio.file.Files.writeString(yaml, """
                demo: true
                dataDir: %s
                kb:
                  embeddingProvider: hash
                  ingestOnStart: false
                """.formatted(temp.toAbsolutePath()));
        ConfigLoader.environment = name -> "ONCALL_LENS_CONFIG".equals(name) ? yaml.toString() : null;
        AppConfig config = ConfigLoader.load(null, false, new io.oncalllens.security.SecretRedactor());
        assertTrue(config.demo);
        assertEquals(temp.toAbsolutePath().toString(), config.dataDir.toAbsolutePath().toString());
    }
}
