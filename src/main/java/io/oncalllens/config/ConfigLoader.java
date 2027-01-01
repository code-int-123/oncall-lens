package io.oncalllens.config;

import io.oncalllens.security.SecretRedactor;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ConfigLoader {
    private ConfigLoader() {}

    public static AppConfig load(Path configPath, boolean demoFlag, SecretRedactor redactor) {
        AppConfig config = new AppConfig();
        Path path = configPath;
        if (path == null) {
            String envPath = env("ONCALL_LENS_CONFIG");
            if (AppConfig.notBlank(envPath)) {
                path = Path.of(envPath);
            } else if (Files.exists(Path.of("oncall-lens.yaml"))) {
                path = Path.of("oncall-lens.yaml");
            } else if (Files.exists(Path.of("config/oncall-lens.yaml"))) {
                path = Path.of("config/oncall-lens.yaml");
            }
        }
        if (path != null && Files.exists(path)) {
            applyYaml(config, path);
        }
        applyEnv(config);
        if (demoFlag || truthy(env("ONCALL_LENS_DEMO"))) {
            config.demo = true;
        }
        rememberSecrets(config, redactor);
        return config;
    }

    @SuppressWarnings("unchecked")
    static void applyYaml(AppConfig config, Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
            Object loaded = yaml.load(in);
            if (!(loaded instanceof Map<?, ?> root)) {
                return;
            }
            Map<String, Object> map = (Map<String, Object>) root;
            config.demo = bool(map.get("demo"), config.demo);
            config.writesEnabled = bool(map.get("writesEnabled"), config.writesEnabled);
            config.transport = str(map.get("transport"), config.transport);
            if (map.get("http") instanceof Map<?, ?> http) {
                config.httpHost = str(http.get("host"), config.httpHost);
                config.httpPort = integer(http.get("port"), config.httpPort);
            }
            if (map.get("dataDir") != null) {
                config.dataDir = Path.of(String.valueOf(map.get("dataDir")));
            }
            if (map.get("kb") instanceof Map<?, ?> kb) {
                applyKb(config, (Map<String, Object>) kb);
            }
            applyConnectorYaml(config, map);
            applyMetricsYaml(config, map);
            applyReportYaml(config, map);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read config " + path, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static void applyKb(AppConfig config, Map<String, Object> kb) {
        if (kb.get("paths") instanceof List<?> paths) {
            config.kb.paths = new ArrayList<>();
            for (Object p : paths) {
                config.kb.paths.add(String.valueOf(p));
            }
        }
        config.kb.store = str(kb.get("store"), config.kb.store);
        config.kb.storage = str(kb.get("storage"), config.kb.storage);
        config.kb.embeddingProvider = str(kb.get("embeddingProvider"), config.kb.embeddingProvider);
        config.kb.embeddingBatchSize = integer(kb.get("embeddingBatchSize"), config.kb.embeddingBatchSize);
        config.kb.embeddingMaxRetries = integer(kb.get("embeddingMaxRetries"), config.kb.embeddingMaxRetries);
        config.kb.embeddingRetryBackoffMs = integer(kb.get("embeddingRetryBackoffMs"), config.kb.embeddingRetryBackoffMs);
        config.kb.embeddingCacheDir = str(kb.get("embeddingCacheDir"), config.kb.embeddingCacheDir);
        config.kb.localModelUrl = str(kb.get("localModelUrl"), config.kb.localModelUrl);
        config.kb.localTokenizerUrl = str(kb.get("localTokenizerUrl"), config.kb.localTokenizerUrl);
        config.kb.ingestOnStart = bool(kb.get("ingestOnStart"), config.kb.ingestOnStart);
        config.kb.includeConfluence = bool(kb.get("includeConfluence"), config.kb.includeConfluence);
        if (kb.get("openai") instanceof Map<?, ?> openai) {
            Map<String, Object> o = (Map<String, Object>) openai;
            config.kb.openaiBaseUrl = str(o.get("baseUrl"), config.kb.openaiBaseUrl);
            config.kb.openaiApiKey = str(o.get("apiKey"), config.kb.openaiApiKey);
            config.kb.openaiModel = str(o.get("model"), config.kb.openaiModel);
        }
        if (kb.get("azureOpenai") instanceof Map<?, ?> azure) {
            Map<String, Object> a = (Map<String, Object>) azure;
            config.kb.azureOpenai.endpoint = str(a.get("endpoint"), config.kb.azureOpenai.endpoint);
            config.kb.azureOpenai.deployment = str(a.get("deployment"), config.kb.azureOpenai.deployment);
            config.kb.azureOpenai.apiVersion = str(a.get("apiVersion"), config.kb.azureOpenai.apiVersion);
            config.kb.azureOpenai.apiKey = str(a.get("apiKey"), config.kb.azureOpenai.apiKey);
            config.kb.azureOpenai.entraToken = str(a.get("entraToken"), config.kb.azureOpenai.entraToken);
        }
        if (kb.get("bedrock") instanceof Map<?, ?> bedrock) {
            Map<String, Object> b = (Map<String, Object>) bedrock;
            config.kb.bedrock.region = str(b.get("region"), config.kb.bedrock.region);
            config.kb.bedrock.model = str(b.get("model"), config.kb.bedrock.model);
            config.kb.bedrock.accessKey = str(b.get("accessKey"), config.kb.bedrock.accessKey);
            config.kb.bedrock.secretKey = str(b.get("secretKey"), config.kb.bedrock.secretKey);
            config.kb.bedrock.sessionToken = str(b.get("sessionToken"), config.kb.bedrock.sessionToken);
        }
        if (kb.get("gemini") instanceof Map<?, ?> gemini) {
            Map<String, Object> g = (Map<String, Object>) gemini;
            config.kb.gemini.apiKey = str(g.get("apiKey"), config.kb.gemini.apiKey);
            config.kb.gemini.model = str(g.get("model"), config.kb.gemini.model);
        }
        if (kb.get("vertex") instanceof Map<?, ?> vertex) {
            Map<String, Object> v = (Map<String, Object>) vertex;
            config.kb.vertex.project = str(v.get("project"), config.kb.vertex.project);
            config.kb.vertex.location = str(v.get("location"), config.kb.vertex.location);
            config.kb.vertex.model = str(v.get("model"), config.kb.vertex.model);
            config.kb.vertex.accessToken = str(v.get("accessToken"), config.kb.vertex.accessToken);
        }
        if (kb.get("cohere") instanceof Map<?, ?> cohere) {
            Map<String, Object> c = (Map<String, Object>) cohere;
            config.kb.cohere.apiKey = str(c.get("apiKey"), config.kb.cohere.apiKey);
            config.kb.cohere.model = str(c.get("model"), config.kb.cohere.model);
        }
        if (kb.get("voyage") instanceof Map<?, ?> voyage) {
            Map<String, Object> v = (Map<String, Object>) voyage;
            config.kb.voyage.apiKey = str(v.get("apiKey"), config.kb.voyage.apiKey);
            config.kb.voyage.model = str(v.get("model"), config.kb.voyage.model);
        }
        if (kb.get("mistral") instanceof Map<?, ?> mistral) {
            Map<String, Object> m = (Map<String, Object>) mistral;
            config.kb.mistral.apiKey = str(m.get("apiKey"), config.kb.mistral.apiKey);
            config.kb.mistral.model = str(m.get("model"), config.kb.mistral.model);
        }
        if (kb.get("jina") instanceof Map<?, ?> jina) {
            Map<String, Object> j = (Map<String, Object>) jina;
            config.kb.jina.apiKey = str(j.get("apiKey"), config.kb.jina.apiKey);
            config.kb.jina.model = str(j.get("model"), config.kb.jina.model);
        }
        if (kb.get("ollama") instanceof Map<?, ?> ollama) {
            Map<String, Object> o = (Map<String, Object>) ollama;
            config.kb.ollama.url = str(o.get("url"), config.kb.ollama.url);
            config.kb.ollama.model = str(o.get("model"), config.kb.ollama.model);
        }
        if (kb.get("postgres") instanceof Map<?, ?> postgres) {
            Map<String, Object> p = (Map<String, Object>) postgres;
            config.kb.postgresUrl = str(p.get("url"), config.kb.postgresUrl);
            config.kb.postgresUser = str(p.get("user"), config.kb.postgresUser);
            config.kb.postgresPassword = str(p.get("password"), config.kb.postgresPassword);
        }
    }

    @SuppressWarnings("unchecked")
    private static void applyConnectorYaml(AppConfig config, Map<String, Object> map) {
        if (map.get("pagerduty") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.pagerduty.apiToken = str(c.get("apiToken"), config.pagerduty.apiToken);
            config.pagerduty.apiBase = str(c.get("apiBase"), config.pagerduty.apiBase);
        }
        if (map.get("opsgenie") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.opsgenie.apiKey = str(c.get("apiKey"), config.opsgenie.apiKey);
            config.opsgenie.apiBase = str(c.get("apiBase"), config.opsgenie.apiBase);
        }
        if (map.get("sentry") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.sentry.authToken = str(c.get("authToken"), config.sentry.authToken);
            config.sentry.organization = str(c.get("organization"), config.sentry.organization);
            config.sentry.apiBase = str(c.get("apiBase"), config.sentry.apiBase);
        }
        if (map.get("grafana") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.grafana.url = str(c.get("url"), config.grafana.url);
            config.grafana.token = str(c.get("token"), config.grafana.token);
            config.grafana.prometheusDatasourceUid = str(c.get("prometheusDatasourceUid"), config.grafana.prometheusDatasourceUid);
            config.grafana.lokiDatasourceUid = str(c.get("lokiDatasourceUid"), config.grafana.lokiDatasourceUid);
        }
        if (map.get("datadog") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.datadog.apiKey = str(c.get("apiKey"), config.datadog.apiKey);
            config.datadog.appKey = str(c.get("appKey"), config.datadog.appKey);
            config.datadog.site = str(c.get("site"), config.datadog.site);
        }
        if (map.get("jira") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.jira.baseUrl = str(c.get("baseUrl"), config.jira.baseUrl);
            config.jira.email = str(c.get("email"), config.jira.email);
            config.jira.apiToken = str(c.get("apiToken"), config.jira.apiToken);
        }
        if (map.get("zendesk") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.zendesk.subdomain = str(c.get("subdomain"), config.zendesk.subdomain);
            config.zendesk.email = str(c.get("email"), config.zendesk.email);
            config.zendesk.apiToken = str(c.get("apiToken"), config.zendesk.apiToken);
        }
        if (map.get("slack") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.slack.botToken = str(c.get("botToken"), config.slack.botToken);
        }
        if (map.get("confluence") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.confluence.baseUrl = str(c.get("baseUrl"), config.confluence.baseUrl);
            config.confluence.email = str(c.get("email"), config.confluence.email);
            config.confluence.apiToken = str(c.get("apiToken"), config.confluence.apiToken);
            config.confluence.spaceKey = str(c.get("spaceKey"), config.confluence.spaceKey);
        }
        if (map.get("servicenow") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.servicenow.url = str(c.get("url"), config.servicenow.url);
            config.servicenow.instance = str(c.get("instance"), config.servicenow.instance);
            config.servicenow.token = str(c.get("token"), config.servicenow.token);
            config.servicenow.user = str(c.get("user"), config.servicenow.user);
            config.servicenow.password = str(c.get("password"), config.servicenow.password);
        }
    }

    @SuppressWarnings("unchecked")
    private static void applyMetricsYaml(AppConfig config, Map<String, Object> map) {
        if (!(map.get("metrics") instanceof Map<?, ?> metrics)) {
            return;
        }
        Object sources = ((Map<String, Object>) metrics).get("sources");
        if (!(sources instanceof List<?> list)) {
            return;
        }
        config.metricsSources = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> raw)) {
                continue;
            }
            Map<String, Object> c = (Map<String, Object>) raw;
            AppConfig.MetricsSourceConfig source = new AppConfig.MetricsSourceConfig();
            source.name = str(c.get("name"), source.name);
            source.type = str(c.get("type"), source.type);
            source.url = str(c.get("url"), source.url);
            source.tenantHeader = str(c.get("tenantHeader"), source.tenantHeader);
            source.tenant = str(c.get("tenant"), source.tenant);
            source.bearerToken = str(c.get("bearerToken"), source.bearerToken);
            source.username = str(c.get("username"), source.username);
            source.password = str(c.get("password"), source.password);
            source.token = str(c.get("token"), source.token);
            source.org = str(c.get("org"), source.org);
            source.bucket = str(c.get("bucket"), source.bucket);
            source.version = str(c.get("version"), source.version);
            source.database = str(c.get("database"), source.database);
            source.apiKey = str(c.get("apiKey"), source.apiKey);
            source.index = str(c.get("index"), source.index);
            source.logIndex = str(c.get("logIndex"), source.logIndex);
            source.defaultQuery = str(c.get("defaultQuery"), source.defaultQuery);
            config.metricsSources.add(source);
        }
    }

    @SuppressWarnings("unchecked")
    private static void applyReportYaml(AppConfig config, Map<String, Object> map) {
        if (!(map.get("report") instanceof Map<?, ?> report)) {
            return;
        }
        Map<String, Object> c = (Map<String, Object>) report;
        config.report.templatesDir = str(c.get("templatesDir"), config.report.templatesDir);
        config.report.defaultFormat = str(c.get("defaultFormat"), config.report.defaultFormat);
    }

    static void applyEnv(AppConfig config) {
        config.writesEnabled = truthy(env("ONCALL_LENS_WRITES_ENABLED")) || config.writesEnabled;
        if (AppConfig.notBlank(env("ONCALL_LENS_TRANSPORT"))) {
            config.transport = env("ONCALL_LENS_TRANSPORT");
        }
        if (AppConfig.notBlank(env("ONCALL_LENS_HTTP_HOST"))) {
            config.httpHost = env("ONCALL_LENS_HTTP_HOST");
        }
        if (AppConfig.notBlank(env("ONCALL_LENS_HTTP_PORT"))) {
            config.httpPort = Integer.parseInt(env("ONCALL_LENS_HTTP_PORT"));
        }
        if (AppConfig.notBlank(env("ONCALL_LENS_DATA_DIR"))) {
            config.dataDir = Path.of(env("ONCALL_LENS_DATA_DIR"));
        }
        overlay(env("PAGERDUTY_API_TOKEN"), v -> config.pagerduty.apiToken = v);
        overlay(env("OPSGENIE_API_KEY"), v -> config.opsgenie.apiKey = v);
        overlay(env("SENTRY_AUTH_TOKEN"), v -> config.sentry.authToken = v);
        overlay(env("SENTRY_ORG"), v -> config.sentry.organization = v);
        overlay(env("GRAFANA_URL"), v -> config.grafana.url = v);
        overlay(env("GRAFANA_TOKEN"), v -> config.grafana.token = v);
        overlay(env("GRAFANA_PROMETHEUS_UID"), v -> config.grafana.prometheusDatasourceUid = v);
        overlay(env("GRAFANA_LOKI_UID"), v -> config.grafana.lokiDatasourceUid = v);
        overlay(env("DATADOG_API_KEY"), v -> config.datadog.apiKey = v);
        overlay(env("DATADOG_APP_KEY"), v -> config.datadog.appKey = v);
        overlay(env("DATADOG_SITE"), v -> config.datadog.site = v);
        overlay(env("JIRA_BASE_URL"), v -> config.jira.baseUrl = v);
        overlay(env("JIRA_EMAIL"), v -> config.jira.email = v);
        overlay(env("JIRA_API_TOKEN"), v -> config.jira.apiToken = v);
        overlay(env("ZENDESK_SUBDOMAIN"), v -> config.zendesk.subdomain = v);
        overlay(env("ZENDESK_EMAIL"), v -> config.zendesk.email = v);
        overlay(env("ZENDESK_API_TOKEN"), v -> config.zendesk.apiToken = v);
        overlay(env("SLACK_BOT_TOKEN"), v -> config.slack.botToken = v);
        overlay(env("CONFLUENCE_BASE_URL"), v -> config.confluence.baseUrl = v);
        overlay(env("CONFLUENCE_EMAIL"), v -> config.confluence.email = v);
        overlay(env("CONFLUENCE_API_TOKEN"), v -> config.confluence.apiToken = v);
        overlay(env("CONFLUENCE_SPACE_KEY"), v -> config.confluence.spaceKey = v);
        overlay(env("ONCALL_LENS_EMBEDDING_PROVIDER"), v -> config.kb.embeddingProvider = v);
        overlay(env("OPENAI_API_KEY"), v -> config.kb.openaiApiKey = v);
        overlay(env("OPENAI_BASE_URL"), v -> config.kb.openaiBaseUrl = v);
        overlay(env("OPENAI_EMBEDDING_MODEL"), v -> config.kb.openaiModel = v);
        overlay(env("ONCALL_LENS_EMBEDDING_CACHE_DIR"), v -> config.kb.embeddingCacheDir = v);
        overlay(env("ONCALL_LENS_LOCAL_MODEL_URL"), v -> config.kb.localModelUrl = v);
        overlay(env("ONCALL_LENS_LOCAL_TOKENIZER_URL"), v -> config.kb.localTokenizerUrl = v);
        overlay(env("AZURE_OPENAI_ENDPOINT"), v -> config.kb.azureOpenai.endpoint = v);
        overlay(env("AZURE_OPENAI_API_KEY"), v -> config.kb.azureOpenai.apiKey = v);
        overlay(env("AZURE_OPENAI_DEPLOYMENT"), v -> config.kb.azureOpenai.deployment = v);
        overlay(env("AZURE_OPENAI_API_VERSION"), v -> config.kb.azureOpenai.apiVersion = v);
        overlay(env("AZURE_OPENAI_ENTRA_TOKEN"), v -> config.kb.azureOpenai.entraToken = v);
        overlay(env("AWS_REGION"), v -> config.kb.bedrock.region = v);
        overlay(env("AWS_ACCESS_KEY_ID"), v -> config.kb.bedrock.accessKey = v);
        overlay(env("AWS_SECRET_ACCESS_KEY"), v -> config.kb.bedrock.secretKey = v);
        overlay(env("AWS_SESSION_TOKEN"), v -> config.kb.bedrock.sessionToken = v);
        overlay(env("BEDROCK_EMBEDDING_MODEL"), v -> config.kb.bedrock.model = v);
        overlay(env("GEMINI_API_KEY"), v -> config.kb.gemini.apiKey = v);
        overlay(env("GEMINI_EMBEDDING_MODEL"), v -> config.kb.gemini.model = v);
        overlay(env("VERTEX_PROJECT"), v -> config.kb.vertex.project = v);
        overlay(env("VERTEX_LOCATION"), v -> config.kb.vertex.location = v);
        overlay(env("VERTEX_ACCESS_TOKEN"), v -> config.kb.vertex.accessToken = v);
        overlay(env("VERTEX_EMBEDDING_MODEL"), v -> config.kb.vertex.model = v);
        overlay(env("GOOGLE_CLOUD_PROJECT"), v -> config.kb.vertex.project = v);
        overlay(env("COHERE_API_KEY"), v -> config.kb.cohere.apiKey = v);
        overlay(env("COHERE_EMBEDDING_MODEL"), v -> config.kb.cohere.model = v);
        overlay(env("VOYAGE_API_KEY"), v -> config.kb.voyage.apiKey = v);
        overlay(env("VOYAGE_EMBEDDING_MODEL"), v -> config.kb.voyage.model = v);
        overlay(env("MISTRAL_API_KEY"), v -> config.kb.mistral.apiKey = v);
        overlay(env("MISTRAL_EMBEDDING_MODEL"), v -> config.kb.mistral.model = v);
        overlay(env("JINA_API_KEY"), v -> config.kb.jina.apiKey = v);
        overlay(env("JINA_EMBEDDING_MODEL"), v -> config.kb.jina.model = v);
        overlay(env("OLLAMA_URL"), v -> config.kb.ollama.url = v);
        overlay(env("OLLAMA_EMBEDDING_MODEL"), v -> config.kb.ollama.model = v);
        overlay(env("ONCALL_LENS_KB_STORE"), v -> config.kb.store = v);
        overlay(env("ONCALL_LENS_KB_STORAGE"), v -> config.kb.storage = v);
        overlay(env("ONCALL_LENS_POSTGRES_URL"), v -> config.kb.postgresUrl = v);
        overlay(env("ONCALL_LENS_POSTGRES_USER"), v -> config.kb.postgresUser = v);
        overlay(env("ONCALL_LENS_POSTGRES_PASSWORD"), v -> config.kb.postgresPassword = v);
        overlay(env("SERVICENOW_URL"), v -> config.servicenow.url = v);
        overlay(env("SERVICENOW_INSTANCE"), v -> config.servicenow.instance = v);
        overlay(env("SERVICENOW_TOKEN"), v -> config.servicenow.token = v);
        overlay(env("SERVICENOW_USER"), v -> config.servicenow.user = v);
        overlay(env("SERVICENOW_PASSWORD"), v -> config.servicenow.password = v);
        overlay(env("ONCALL_LENS_REPORT_TEMPLATES_DIR"), v -> config.report.templatesDir = v);
        addEnvSource(config, "prometheus", "prometheus", env("PROMETHEUS_URL"), env("PROMETHEUS_TOKEN"),
                env("PROMETHEUS_USER"), env("PROMETHEUS_PASSWORD"), env("PROMETHEUS_TENANT"));
        addEnvSource(config, "thanos", "thanos", env("THANOS_URL"), env("THANOS_TOKEN"),
                env("THANOS_USER"), env("THANOS_PASSWORD"), env("THANOS_TENANT"));
        addEnvSource(config, "mimir", "mimir", env("MIMIR_URL"), env("MIMIR_TOKEN"),
                env("MIMIR_USER"), env("MIMIR_PASSWORD"), env("MIMIR_TENANT"));
        addEnvSource(config, "cortex", "cortex", env("CORTEX_URL"), env("CORTEX_TOKEN"),
                env("CORTEX_USER"), env("CORTEX_PASSWORD"), env("CORTEX_TENANT"));
        addEnvSource(config, "victoriametrics", "victoriametrics", env("VICTORIAMETRICS_URL"), env("VICTORIAMETRICS_TOKEN"),
                env("VICTORIAMETRICS_USER"), env("VICTORIAMETRICS_PASSWORD"), env("VICTORIAMETRICS_TENANT"));
        if (AppConfig.notBlank(env("INFLUX_URL")) && config.metricsSources.stream().noneMatch(s -> "influxdb".equals(s.name))) {
            AppConfig.MetricsSourceConfig influx = new AppConfig.MetricsSourceConfig();
            influx.name = "influxdb";
            influx.type = "influxdb";
            influx.url = env("INFLUX_URL");
            overlay(env("INFLUX_TOKEN"), v -> influx.token = v);
            overlay(env("INFLUX_ORG"), v -> influx.org = v);
            overlay(env("INFLUX_BUCKET"), v -> influx.bucket = v);
            overlay(env("INFLUX_VERSION"), v -> influx.version = v);
            overlay(env("INFLUX_DATABASE"), v -> influx.database = v);
            config.metricsSources.add(influx);
        }
        if (AppConfig.notBlank(env("ELASTICSEARCH_URL")) && config.metricsSources.stream().noneMatch(s -> "elasticsearch".equals(s.name))) {
            AppConfig.MetricsSourceConfig es = new AppConfig.MetricsSourceConfig();
            es.name = "elasticsearch";
            es.type = env("OPENSEARCH_URL") != null ? "opensearch" : "elasticsearch";
            es.url = env("ELASTICSEARCH_URL");
            overlay(env("ELASTICSEARCH_API_KEY"), v -> es.apiKey = v);
            overlay(env("ELASTICSEARCH_TOKEN"), v -> es.bearerToken = v);
            overlay(env("ELASTICSEARCH_USER"), v -> es.username = v);
            overlay(env("ELASTICSEARCH_PASSWORD"), v -> es.password = v);
            overlay(env("ELASTICSEARCH_INDEX"), v -> es.index = v);
            overlay(env("ELASTICSEARCH_LOG_INDEX"), v -> es.logIndex = v);
            config.metricsSources.add(es);
        }
        if (AppConfig.notBlank(env("OPENSEARCH_URL")) && config.metricsSources.stream().noneMatch(s -> "opensearch".equals(s.name))) {
            AppConfig.MetricsSourceConfig os = new AppConfig.MetricsSourceConfig();
            os.name = "opensearch";
            os.type = "opensearch";
            os.url = env("OPENSEARCH_URL");
            overlay(env("OPENSEARCH_API_KEY"), v -> os.apiKey = v);
            overlay(env("OPENSEARCH_TOKEN"), v -> os.bearerToken = v);
            overlay(env("OPENSEARCH_USER"), v -> os.username = v);
            overlay(env("OPENSEARCH_PASSWORD"), v -> os.password = v);
            config.metricsSources.add(os);
        }
    }

    private static void addEnvSource(AppConfig config, String name, String type, String url, String token,
                                     String user, String password, String tenant) {
        if (!AppConfig.notBlank(url) || config.metricsSources.stream().anyMatch(s -> name.equals(s.name))) {
            return;
        }
        AppConfig.MetricsSourceConfig source = new AppConfig.MetricsSourceConfig();
        source.name = name;
        source.type = type;
        source.url = url;
        overlay(token, v -> source.bearerToken = v);
        overlay(user, v -> source.username = v);
        overlay(password, v -> source.password = v);
        overlay(tenant, v -> source.tenant = v);
        config.metricsSources.add(source);
    }

    private static void rememberSecrets(AppConfig config, SecretRedactor redactor) {
        if (redactor == null) {
            return;
        }
        redactor.remember(config.pagerduty.apiToken);
        redactor.remember(config.opsgenie.apiKey);
        redactor.remember(config.sentry.authToken);
        redactor.remember(config.grafana.token);
        redactor.remember(config.datadog.apiKey);
        redactor.remember(config.datadog.appKey);
        redactor.remember(config.jira.apiToken);
        redactor.remember(config.zendesk.apiToken);
        redactor.remember(config.slack.botToken);
        redactor.remember(config.confluence.apiToken);
        redactor.remember(config.servicenow.token);
        redactor.remember(config.servicenow.password);
        redactor.remember(config.kb.openaiApiKey);
        redactor.remember(config.kb.postgresPassword);
        redactor.remember(config.kb.azureOpenai.apiKey);
        redactor.remember(config.kb.azureOpenai.entraToken);
        redactor.remember(config.kb.bedrock.accessKey);
        redactor.remember(config.kb.bedrock.secretKey);
        redactor.remember(config.kb.bedrock.sessionToken);
        redactor.remember(config.kb.gemini.apiKey);
        redactor.remember(config.kb.vertex.accessToken);
        redactor.remember(config.kb.cohere.apiKey);
        redactor.remember(config.kb.voyage.apiKey);
        redactor.remember(config.kb.mistral.apiKey);
        redactor.remember(config.kb.jina.apiKey);
        for (AppConfig.MetricsSourceConfig source : config.metricsSources) {
            redactor.remember(source.bearerToken);
            redactor.remember(source.password);
            redactor.remember(source.token);
            redactor.remember(source.apiKey);
        }
    }

    private static void overlay(String value, java.util.function.Consumer<String> setter) {
        if (AppConfig.notBlank(value)) {
            setter.accept(value);
        }
    }

    private static String env(String key) {
        return System.getenv(key);
    }

    private static boolean truthy(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim().toLowerCase();
        return v.equals("1") || v.equals("true") || v.equals("yes") || v.equals("on");
    }

    private static boolean bool(Object value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Boolean b) {
            return b;
        }
        return truthy(String.valueOf(value));
    }

    private static int integer(Object value, int fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number n) {
            return n.intValue();
        }
        return Integer.parseInt(String.valueOf(value));
    }

    private static String str(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String s = String.valueOf(value);
        return s.isBlank() ? fallback : s;
    }
}
