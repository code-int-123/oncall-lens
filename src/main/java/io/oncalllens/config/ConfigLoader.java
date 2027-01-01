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
        config.kb.embeddingProvider = str(kb.get("embeddingProvider"), config.kb.embeddingProvider);
        config.kb.ingestOnStart = bool(kb.get("ingestOnStart"), config.kb.ingestOnStart);
        config.kb.includeConfluence = bool(kb.get("includeConfluence"), config.kb.includeConfluence);
        if (kb.get("openai") instanceof Map<?, ?> openai) {
            Map<String, Object> o = (Map<String, Object>) openai;
            config.kb.openaiBaseUrl = str(o.get("baseUrl"), config.kb.openaiBaseUrl);
            config.kb.openaiApiKey = str(o.get("apiKey"), config.kb.openaiApiKey);
            config.kb.openaiModel = str(o.get("model"), config.kb.openaiModel);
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
        overlay(env("ONCALL_LENS_KB_STORE"), v -> config.kb.store = v);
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
        redactor.remember(config.kb.openaiApiKey);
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
