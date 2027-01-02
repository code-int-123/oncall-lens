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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ConfigLoader {
    static java.util.function.Function<String, String> environment = System::getenv;

    private ConfigLoader() {}

    public static AppConfig load(Path configPath, boolean demoFlag, SecretRedactor redactor) {
        AppConfig config = new AppConfig();
        Path path = resolvePath(configPath);
        if (path != null && Files.exists(path)) {
            applyYaml(config, path);
        }
        applyEnv(config);
        if (demoFlag || truthy(env("ONCALL_LENS_DEMO"))) {
            config.demo = true;
        }
        validate(config);
        rememberSecrets(config, redactor);
        return config;
    }

    /** The file that load reads, or null when only environment variables apply. It may not exist. */
    public static Path resolvePath(Path configPath) {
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
        return path;
    }

    @SuppressWarnings("unchecked")
    static void applyYaml(AppConfig config, Path path) {
        try (InputStream in = Files.newInputStream(path)) {
            Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
            Object loaded = yaml.load(in);
            if (loaded == null) {
                return;
            }
            if (!(loaded instanceof Map<?, ?> root)) {
                throw new IllegalStateException("Invalid YAML config " + path + ": root must be a mapping");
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
            applyChangeYaml(config, map);
            applySecurityYaml(config, map);
            applyPluginYaml(config, map);
            applyV050Yaml(config, map);
            applyV060Yaml(config, map);
            if (map.get("connectors") instanceof List<?> names) {
                config.connectors = new ArrayList<>();
                for (Object name : names) {
                    config.connectors.add(String.valueOf(name));
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read config " + path, e);
        } catch (RuntimeException e) {
            if (e instanceof IllegalStateException) {
                throw e;
            }
            throw new IllegalStateException("Invalid YAML config " + path + ": " + e.getMessage(), e);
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
        if (kb.get("defaultAllowedTeams") instanceof List<?> teams) {
            config.kb.defaultAllowedTeams = new ArrayList<>();
            for (Object team : teams) {
                config.kb.defaultAllowedTeams.add(String.valueOf(team));
            }
        }
        if (kb.get("spaceTeams") instanceof Map<?, ?> spaceTeams) {
            config.kb.spaceTeams = new java.util.LinkedHashMap<>();
            spaceTeams.forEach((space, value) -> {
                List<String> allowed = new ArrayList<>();
                if (value instanceof List<?> list) {
                    for (Object team : list) {
                        allowed.add(String.valueOf(team));
                    }
                } else if (value != null) {
                    allowed.add(String.valueOf(value));
                }
                config.kb.spaceTeams.put(String.valueOf(space), allowed);
            });
        }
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
            config.kb.bedrock.endpoint = str(b.get("endpoint"), config.kb.bedrock.endpoint);
        }
        if (kb.get("gemini") instanceof Map<?, ?> gemini) {
            Map<String, Object> g = (Map<String, Object>) gemini;
            config.kb.gemini.apiKey = str(g.get("apiKey"), config.kb.gemini.apiKey);
            config.kb.gemini.model = str(g.get("model"), config.kb.gemini.model);
            config.kb.gemini.baseUrl = str(g.get("baseUrl"), config.kb.gemini.baseUrl);
        }
        if (kb.get("vertex") instanceof Map<?, ?> vertex) {
            Map<String, Object> v = (Map<String, Object>) vertex;
            config.kb.vertex.project = str(v.get("project"), config.kb.vertex.project);
            config.kb.vertex.location = str(v.get("location"), config.kb.vertex.location);
            config.kb.vertex.model = str(v.get("model"), config.kb.vertex.model);
            config.kb.vertex.accessToken = str(v.get("accessToken"), config.kb.vertex.accessToken);
            config.kb.vertex.baseUrl = str(v.get("baseUrl"), config.kb.vertex.baseUrl);
        }
        if (kb.get("cohere") instanceof Map<?, ?> cohere) {
            Map<String, Object> c = (Map<String, Object>) cohere;
            config.kb.cohere.apiKey = str(c.get("apiKey"), config.kb.cohere.apiKey);
            config.kb.cohere.model = str(c.get("model"), config.kb.cohere.model);
            config.kb.cohere.baseUrl = str(c.get("baseUrl"), config.kb.cohere.baseUrl);
        }
        if (kb.get("voyage") instanceof Map<?, ?> voyage) {
            Map<String, Object> v = (Map<String, Object>) voyage;
            config.kb.voyage.apiKey = str(v.get("apiKey"), config.kb.voyage.apiKey);
            config.kb.voyage.model = str(v.get("model"), config.kb.voyage.model);
            config.kb.voyage.baseUrl = str(v.get("baseUrl"), config.kb.voyage.baseUrl);
        }
        if (kb.get("mistral") instanceof Map<?, ?> mistral) {
            Map<String, Object> m = (Map<String, Object>) mistral;
            config.kb.mistral.apiKey = str(m.get("apiKey"), config.kb.mistral.apiKey);
            config.kb.mistral.model = str(m.get("model"), config.kb.mistral.model);
            config.kb.mistral.baseUrl = str(m.get("baseUrl"), config.kb.mistral.baseUrl);
        }
        if (kb.get("jina") instanceof Map<?, ?> jina) {
            Map<String, Object> j = (Map<String, Object>) jina;
            config.kb.jina.apiKey = str(j.get("apiKey"), config.kb.jina.apiKey);
            config.kb.jina.model = str(j.get("model"), config.kb.jina.model);
            config.kb.jina.baseUrl = str(j.get("baseUrl"), config.kb.jina.baseUrl);
        }
        if (kb.get("ollama") instanceof Map<?, ?> ollama) {
            Map<String, Object> o = (Map<String, Object>) ollama;
            config.kb.ollama.url = str(o.get("url"), str(o.get("baseUrl"), config.kb.ollama.url));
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
            applyOauth(config.pagerduty.oauth, c.get("oauth"));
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
            config.datadog.apiBase = str(c.get("apiBase"), config.datadog.apiBase);
        }
        if (map.get("jira") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.jira.baseUrl = str(c.get("baseUrl"), config.jira.baseUrl);
            config.jira.email = str(c.get("email"), config.jira.email);
            config.jira.apiToken = str(c.get("apiToken"), config.jira.apiToken);
            applyOauth(config.jira.oauth, c.get("oauth"));
        }
        if (map.get("zendesk") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.zendesk.subdomain = str(c.get("subdomain"), config.zendesk.subdomain);
            config.zendesk.email = str(c.get("email"), config.zendesk.email);
            config.zendesk.apiToken = str(c.get("apiToken"), config.zendesk.apiToken);
            config.zendesk.apiBase = str(c.get("apiBase"), config.zendesk.apiBase);
            applyOauth(config.zendesk.oauth, c.get("oauth"));
        }
        if (map.get("slack") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.slack.botToken = str(c.get("botToken"), config.slack.botToken);
            config.slack.apiBase = str(c.get("apiBase"), config.slack.apiBase);
            applyOauth(config.slack.oauth, c.get("oauth"));
        }
        if (map.get("confluence") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.confluence.baseUrl = str(c.get("baseUrl"), config.confluence.baseUrl);
            config.confluence.email = str(c.get("email"), config.confluence.email);
            config.confluence.apiToken = str(c.get("apiToken"), config.confluence.apiToken);
            config.confluence.spaceKey = str(c.get("spaceKey"), config.confluence.spaceKey);
            applyOauth(config.confluence.oauth, c.get("oauth"));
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
    private static void applyChangeYaml(AppConfig config, Map<String, Object> map) {
        if (map.get("kubernetes") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.kubernetes.kubeconfig = str(c.get("kubeconfig"), config.kubernetes.kubeconfig);
            config.kubernetes.server = str(c.get("server"), config.kubernetes.server);
            config.kubernetes.token = str(c.get("token"), config.kubernetes.token);
            config.kubernetes.namespace = str(c.get("namespace"), config.kubernetes.namespace);
            config.kubernetes.insecureSkipTlsVerify = bool(c.get("insecureSkipTlsVerify"), config.kubernetes.insecureSkipTlsVerify);
        }
        if (map.get("github") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.github.token = str(c.get("token"), config.github.token);
            config.github.owner = str(c.get("owner"), config.github.owner);
            config.github.repo = str(c.get("repo"), config.github.repo);
            config.github.apiBase = str(c.get("apiBase"), config.github.apiBase);
            if (c.get("repos") instanceof List<?> repos) {
                config.github.repos = new ArrayList<>();
                for (Object repo : repos) {
                    config.github.repos.add(String.valueOf(repo));
                }
            }
        }
        if (map.get("argocd") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.argocd.url = str(c.get("url"), config.argocd.url);
            config.argocd.token = str(c.get("token"), config.argocd.token);
        }
        if (map.get("cloudtrail") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.cloudtrail.region = str(c.get("region"), config.cloudtrail.region);
            config.cloudtrail.accessKey = str(c.get("accessKey"), config.cloudtrail.accessKey);
            config.cloudtrail.secretKey = str(c.get("secretKey"), config.cloudtrail.secretKey);
            config.cloudtrail.sessionToken = str(c.get("sessionToken"), config.cloudtrail.sessionToken);
            config.cloudtrail.endpoint = str(c.get("endpoint"), config.cloudtrail.endpoint);
        }
        if (map.get("azureActivity") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.azureActivity.subscriptionId = str(c.get("subscriptionId"), config.azureActivity.subscriptionId);
            config.azureActivity.accessToken = str(c.get("accessToken"), config.azureActivity.accessToken);
            config.azureActivity.endpoint = str(c.get("endpoint"), config.azureActivity.endpoint);
        }
        if (map.get("tempo") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.tempo.url = str(c.get("url"), config.tempo.url);
            config.tempo.token = str(c.get("token"), config.tempo.token);
            config.tempo.tenant = str(c.get("tenant"), config.tempo.tenant);
            config.tempo.tenantHeader = str(c.get("tenantHeader"), config.tempo.tenantHeader);
        }
        if (map.get("jaeger") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.jaeger.url = str(c.get("url"), config.jaeger.url);
            config.jaeger.token = str(c.get("token"), config.jaeger.token);
        }
    }

    @SuppressWarnings("unchecked")
    private static void applySecurityYaml(AppConfig config, Map<String, Object> map) {
        if (!(map.get("security") instanceof Map<?, ?> security)) {
            return;
        }
        Map<String, Object> root = (Map<String, Object>) security;
        if (root.get("oidc") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.security.oidc.enabled = bool(c.get("enabled"), config.security.oidc.enabled);
            config.security.oidc.issuer = str(c.get("issuer"), config.security.oidc.issuer);
            config.security.oidc.audience = str(c.get("audience"), config.security.oidc.audience);
            config.security.oidc.jwksUri = str(c.get("jwksUri"), config.security.oidc.jwksUri);
            config.security.oidc.groupsClaim = str(c.get("groupsClaim"), config.security.oidc.groupsClaim);
            if (c.get("teamMapping") instanceof Map<?, ?> mapping) {
                mapping.forEach((k, v) -> config.security.oidc.teamMapping.put(String.valueOf(k), String.valueOf(v)));
            }
            if (c.get("adminGroups") instanceof List<?> groups) {
                config.security.oidc.adminGroups = new ArrayList<>();
                for (Object group : groups) {
                    config.security.oidc.adminGroups.add(String.valueOf(group));
                }
            }
        }
        if (root.get("pii") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            if (c.get("enabled") != null) {
                config.security.pii.enabled = bool(c.get("enabled"), true);
            }
            config.security.pii.redactIps = bool(c.get("redactIps"), config.security.pii.redactIps);
            if (c.get("extraPatterns") instanceof List<?> patterns) {
                config.security.pii.extraPatterns = new ArrayList<>();
                for (Object pattern : patterns) {
                    config.security.pii.extraPatterns.add(String.valueOf(pattern));
                }
            }
        }
        if (root.get("audit") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.security.audit.enabled = bool(c.get("enabled"), config.security.audit.enabled);
            config.security.audit.storage = str(c.get("storage"), config.security.audit.storage);
            config.security.audit.sqlitePath = str(c.get("sqlitePath"), config.security.audit.sqlitePath);
            config.security.audit.jsonlPath = str(c.get("jsonlPath"), config.security.audit.jsonlPath);
            config.security.audit.retentionDays = integer(c.get("retentionDays"), config.security.audit.retentionDays);
            if (c.get("postgres") instanceof Map<?, ?> postgres) {
                Map<String, Object> p = (Map<String, Object>) postgres;
                config.security.audit.postgresUrl = str(p.get("url"), config.security.audit.postgresUrl);
                config.security.audit.postgresUser = str(p.get("user"), config.security.audit.postgresUser);
                config.security.audit.postgresPassword = str(p.get("password"), config.security.audit.postgresPassword);
            }
        }
        if (root.get("approvals") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.security.approvals.required = bool(c.get("required"), config.security.approvals.required);
            config.security.approvals.allowSelfApprove = bool(c.get("allowSelfApprove"), config.security.approvals.allowSelfApprove);
            config.security.approvals.expiryMinutes = integer(c.get("expiryMinutes"), config.security.approvals.expiryMinutes);
        }
        if (root.get("oauth") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.security.oauth.tokenKey = str(c.get("tokenKey"), config.security.oauth.tokenKey);
            config.security.oauth.store = str(c.get("store"), config.security.oauth.store);
        }
        if (root.get("kb") instanceof Map<?, ?> m) {
            Map<String, Object> c = (Map<String, Object>) m;
            config.security.kb.enforce = bool(c.get("enforce"), config.security.kb.enforce);
        }
    }

    @SuppressWarnings("unchecked")
    private static void applyOauth(AppConfig.OAuthApp oauth, Object raw) {
        if (!(raw instanceof Map<?, ?> m) || oauth == null) {
            return;
        }
        Map<String, Object> c = (Map<String, Object>) m;
        oauth.clientId = str(c.get("clientId"), oauth.clientId);
        oauth.clientSecret = str(c.get("clientSecret"), oauth.clientSecret);
        oauth.refreshToken = str(c.get("refreshToken"), oauth.refreshToken);
        oauth.accessToken = str(c.get("accessToken"), oauth.accessToken);
        oauth.tokenUrl = str(c.get("tokenUrl"), oauth.tokenUrl);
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
        overlay(env("ONCALL_LENS_PLUGINS_DIR"), v -> config.plugins.directory = v);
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
        overlay(env("ONCALL_LENS_LLM_PROVIDER"), v -> config.llm.provider = v);
        overlay(env("ONCALL_LENS_LLM_MODEL"), v -> config.llm.model = v);
        overlay(env("ONCALL_LENS_LLM_API_KEY"), v -> config.llm.apiKey = v);
        overlay(env("ONCALL_LENS_LLM_BASE_URL"), v -> config.llm.baseUrl = v);
        overlay(env("XAI_API_KEY"), v -> {
            if (!AppConfig.notBlank(config.llm.apiKey)) {
                config.llm.apiKey = v;
            }
        });
        overlay(env("ONCALL_LENS_WEBHOOK_PAGERDUTY_SECRET"), v -> config.webhooks.pagerdutySecret = v);
        overlay(env("ONCALL_LENS_WEBHOOK_OPSGENIE_SECRET"), v -> config.webhooks.opsgenieSecret = v);
        overlay(env("ONCALL_LENS_WEBHOOK_ALERTMANAGER_SECRET"), v -> config.webhooks.alertmanagerSecret = v);
        overlay(env("ONCALL_LENS_WEBHOOK_GRAFANA_SECRET"), v -> config.webhooks.grafanaSecret = v);
        overlay(env("ONCALL_LENS_WEBHOOK_DATADOG_SECRET"), v -> config.webhooks.datadogSecret = v);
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
        overlay(env("CLOUDTRAIL_ACCESS_KEY"), v -> config.cloudtrail.accessKey = v);
        overlay(env("CLOUDTRAIL_SECRET_KEY"), v -> config.cloudtrail.secretKey = v);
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
        overlay(env("KUBECONFIG"), v -> config.kubernetes.kubeconfig = v);
        overlay(env("ONCALL_LENS_KUBECONFIG"), v -> config.kubernetes.kubeconfig = v);
        overlay(env("KUBERNETES_SERVER"), v -> config.kubernetes.server = v);
        overlay(env("KUBERNETES_TOKEN"), v -> config.kubernetes.token = v);
        overlay(env("KUBERNETES_NAMESPACE"), v -> config.kubernetes.namespace = v);
        overlay(env("GITHUB_TOKEN"), v -> config.github.token = v);
        overlay(env("GITHUB_OWNER"), v -> config.github.owner = v);
        overlay(env("GITHUB_REPO"), v -> config.github.repo = v);
        overlay(env("GITHUB_API_BASE"), v -> config.github.apiBase = v);
        overlay(env("ARGOCD_URL"), v -> config.argocd.url = v);
        overlay(env("ARGOCD_TOKEN"), v -> config.argocd.token = v);
        overlay(env("CLOUDTRAIL_REGION"), v -> config.cloudtrail.region = v);
        overlay(env("AWS_ACCESS_KEY_ID"), v -> {
            if (!AppConfig.notBlank(config.cloudtrail.accessKey)) {
                config.cloudtrail.accessKey = v;
            }
            config.kb.bedrock.accessKey = v;
        });
        overlay(env("AWS_SECRET_ACCESS_KEY"), v -> {
            if (!AppConfig.notBlank(config.cloudtrail.secretKey)) {
                config.cloudtrail.secretKey = v;
            }
            config.kb.bedrock.secretKey = v;
        });
        overlay(env("AWS_SESSION_TOKEN"), v -> {
            if (!AppConfig.notBlank(config.cloudtrail.sessionToken)) {
                config.cloudtrail.sessionToken = v;
            }
            config.kb.bedrock.sessionToken = v;
        });
        overlay(env("AWS_REGION"), v -> {
            config.cloudtrail.region = v;
            config.kb.bedrock.region = v;
        });
        overlay(env("AZURE_SUBSCRIPTION_ID"), v -> config.azureActivity.subscriptionId = v);
        overlay(env("AZURE_ACCESS_TOKEN"), v -> config.azureActivity.accessToken = v);
        overlay(env("TEMPO_URL"), v -> config.tempo.url = v);
        overlay(env("TEMPO_TOKEN"), v -> config.tempo.token = v);
        overlay(env("TEMPO_TENANT"), v -> config.tempo.tenant = v);
        overlay(env("JAEGER_URL"), v -> config.jaeger.url = v);
        overlay(env("JAEGER_TOKEN"), v -> config.jaeger.token = v);
        overlay(env("ONCALL_LENS_OIDC_ISSUER"), v -> {
            config.security.oidc.issuer = v;
            config.security.oidc.enabled = true;
        });
        overlay(env("ONCALL_LENS_OIDC_AUDIENCE"), v -> config.security.oidc.audience = v);
        overlay(env("ONCALL_LENS_OIDC_JWKS_URI"), v -> config.security.oidc.jwksUri = v);
        overlay(env("ONCALL_LENS_TOKEN_KEY"), v -> config.security.oauth.tokenKey = v);
        overlay(env("ONCALL_LENS_AUDIT_JSONL"), v -> config.security.audit.jsonlPath = v);
        if (truthy(env("ONCALL_LENS_OIDC_ENABLED"))) {
            config.security.oidc.enabled = true;
        }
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
        redactor.remember(config.kubernetes.token);
        redactor.remember(config.github.token);
        redactor.remember(config.argocd.token);
        redactor.remember(config.cloudtrail.accessKey);
        redactor.remember(config.cloudtrail.secretKey);
        redactor.remember(config.cloudtrail.sessionToken);
        redactor.remember(config.azureActivity.accessToken);
        redactor.remember(config.tempo.token);
        redactor.remember(config.jaeger.token);
        redactor.remember(config.security.oauth.tokenKey);
        redactor.remember(config.pagerduty.oauth.clientSecret);
        redactor.remember(config.pagerduty.oauth.refreshToken);
        redactor.remember(config.jira.oauth.clientSecret);
        redactor.remember(config.jira.oauth.refreshToken);
        redactor.remember(config.zendesk.oauth.clientSecret);
        redactor.remember(config.zendesk.oauth.refreshToken);
        redactor.remember(config.slack.oauth.clientSecret);
        redactor.remember(config.slack.oauth.refreshToken);
        redactor.remember(config.confluence.oauth.clientSecret);
        redactor.remember(config.confluence.oauth.refreshToken);
        redactor.remember(config.security.audit.postgresPassword);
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
        redactor.remember(config.llm.apiKey);
        redactor.remember(config.llm.azureApiKey);
        redactor.remember(config.llm.bedrockAccessKey);
        redactor.remember(config.llm.bedrockSecretKey);
        redactor.remember(config.llm.bedrockSessionToken);
        redactor.remember(config.llm.geminiApiKey);
        redactor.remember(config.llm.vertexAccessToken);
        redactor.remember(config.webhooks.pagerdutySecret);
        redactor.remember(config.webhooks.opsgenieSecret);
        redactor.remember(config.webhooks.alertmanagerSecret);
        redactor.remember(config.webhooks.grafanaSecret);
        redactor.remember(config.webhooks.datadogSecret);
        for (AppConfig.MetricsSourceConfig source : config.metricsSources) {
            redactor.remember(source.bearerToken);
            redactor.remember(source.password);
            redactor.remember(source.token);
            redactor.remember(source.apiKey);
        }
        for (AppConfig.HttpConnectorConfig connector : config.httpConnectors) {
            redactor.remember(connector.token);
            redactor.remember(connector.password);
        }
        for (AppConfig.McpProxyConfig proxy : config.mcpProxies) {
            redactor.remember(proxy.token);
        }
        for (Map<String, String> values : config.plugins.config.values()) {
            if (values == null) {
                continue;
            }
            for (Map.Entry<String, String> entry : values.entrySet()) {
                String key = entry.getKey() == null ? "" : entry.getKey().toLowerCase();
                if (key.contains("token") || key.contains("secret") || key.contains("password") || key.contains("key")) {
                    redactor.remember(entry.getValue());
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void applyPluginYaml(AppConfig config, Map<String, Object> map) {
        if (map.get("plugins") instanceof Map<?, ?> plugins) {
            Map<String, Object> p = (Map<String, Object>) plugins;
            config.plugins.directory = str(p.get("directory"), config.plugins.directory);
            config.plugins.requirePins = bool(p.get("requirePins"), config.plugins.requirePins);
            if (p.get("pins") instanceof Map<?, ?> pins) {
                pins.forEach((key, value) -> config.plugins.pins.put(String.valueOf(key), String.valueOf(value)));
            }
            if (p.get("config") instanceof Map<?, ?> pluginConfig) {
                pluginConfig.forEach((id, value) -> {
                    Map<String, String> values = new java.util.LinkedHashMap<>();
                    if (value instanceof Map<?, ?> nested) {
                        nested.forEach((k, v) -> values.put(String.valueOf(k), v == null ? "" : String.valueOf(v)));
                    }
                    config.plugins.config.put(String.valueOf(id), values);
                });
            }
        }
        if (map.get("httpConnectors") instanceof List<?> connectors) {
            for (Object item : connectors) {
                if (item instanceof Map<?, ?> raw) {
                    config.httpConnectors.add(httpConnector((Map<String, Object>) raw));
                }
            }
        }
        if (map.get("mcpProxies") instanceof List<?> proxies) {
            for (Object item : proxies) {
                if (item instanceof Map<?, ?> raw) {
                    config.mcpProxies.add(mcpProxy((Map<String, Object>) raw));
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static AppConfig.HttpConnectorConfig httpConnector(Map<String, Object> raw) {
        AppConfig.HttpConnectorConfig connector = new AppConfig.HttpConnectorConfig();
        connector.id = str(raw.get("id"), "");
        connector.displayName = str(raw.get("displayName"), connector.id);
        connector.enabled = bool(raw.get("enabled"), true);
        connector.baseUrl = str(raw.get("baseUrl"), "");
        if (raw.get("auth") instanceof Map<?, ?> auth) {
            Map<String, Object> a = (Map<String, Object>) auth;
            connector.authType = str(a.get("type"), "none");
            connector.token = str(a.get("token"), "");
            connector.username = str(a.get("username"), "");
            connector.password = str(a.get("password"), "");
            connector.headerName = str(a.get("header"), connector.headerName);
        }
        if (raw.get("rateLimit") instanceof Map<?, ?> rate) {
            Map<String, Object> r = (Map<String, Object>) rate;
            connector.rateLimitPerSecond = r.get("permitsPerSecond") instanceof Number n ? n.doubleValue() : connector.rateLimitPerSecond;
            connector.rateLimitBurst = integer(r.get("burst"), connector.rateLimitBurst);
        }
        if (raw.get("pagination") instanceof Map<?, ?> pagination) {
            Map<String, Object> p = (Map<String, Object>) pagination;
            connector.pagination.style = str(p.get("style"), connector.pagination.style);
            connector.pagination.pageParam = str(p.get("pageParam"), connector.pagination.pageParam);
            connector.pagination.sizeParam = str(p.get("sizeParam"), connector.pagination.sizeParam);
            connector.pagination.pageSize = integer(p.get("pageSize"), connector.pagination.pageSize);
            connector.pagination.startPage = integer(p.get("startPage"), connector.pagination.startPage);
            connector.pagination.cursorParam = str(p.get("cursorParam"), connector.pagination.cursorParam);
            connector.pagination.nextCursorPath = str(p.get("nextCursorPath"), connector.pagination.nextCursorPath);
            connector.pagination.offsetParam = str(p.get("offsetParam"), connector.pagination.offsetParam);
            connector.pagination.maxPages = integer(p.get("maxPages"), connector.pagination.maxPages);
        }
        if (raw.get("endpoints") instanceof Map<?, ?> endpoints) {
            endpoints.forEach((name, value) -> {
                if (value instanceof Map<?, ?> endpointRaw) {
                    connector.endpoints.put(String.valueOf(name), endpoint((Map<String, Object>) endpointRaw));
                }
            });
        }
        return connector;
    }

    @SuppressWarnings("unchecked")
    private static AppConfig.Endpoint endpoint(Map<String, Object> raw) {
        AppConfig.Endpoint endpoint = new AppConfig.Endpoint();
        endpoint.path = str(raw.get("path"), "");
        endpoint.method = str(raw.get("method"), "GET");
        endpoint.items = str(raw.get("items"), "$");
        endpoint.query = str(raw.get("query"), "");
        if (raw.get("fields") instanceof Map<?, ?> fields) {
            fields.forEach((key, value) -> endpoint.fields.put(String.valueOf(key), String.valueOf(value)));
        }
        return endpoint;
    }

    @SuppressWarnings("unchecked")
    private static AppConfig.McpProxyConfig mcpProxy(Map<String, Object> raw) {
        AppConfig.McpProxyConfig proxy = new AppConfig.McpProxyConfig();
        proxy.id = str(raw.get("id"), "");
        proxy.displayName = str(raw.get("displayName"), proxy.id);
        proxy.enabled = bool(raw.get("enabled"), true);
        proxy.url = str(raw.get("url"), "");
        proxy.command = str(raw.get("command"), "");
        proxy.token = str(raw.get("token"), "");
        if (raw.get("args") instanceof List<?> args) {
            for (Object arg : args) {
                proxy.args.add(String.valueOf(arg));
            }
        }
        return proxy;
    }

    private static void overlay(String value, java.util.function.Consumer<String> setter) {
        if (AppConfig.notBlank(value)) {
            setter.accept(value);
        }
    }

    private static String env(String key) {
        return environment.apply(key);
    }

    static void validate(AppConfig config) {
        java.util.Set<String> known = java.util.Set.of(
                "pagerduty", "opsgenie", "sentry", "grafana", "datadog", "jira", "zendesk",
                "slack", "confluence", "servicenow", "demo");
        for (String name : config.connectors) {
            String id = name == null ? "" : name.trim().toLowerCase();
            boolean yaml = config.httpConnectors.stream().anyMatch(c -> id.equalsIgnoreCase(c.id));
            boolean proxy = config.mcpProxies.stream().anyMatch(c -> id.equalsIgnoreCase(c.id));
            if (id.isBlank() || (!known.contains(id) && !yaml && !proxy)) {
                throw new IllegalStateException("Unknown connector: " + name);
            }
        }
        for (AppConfig.HttpConnectorConfig yaml : config.httpConnectors) {
            if (!AppConfig.notBlank(yaml.id) || !AppConfig.notBlank(yaml.baseUrl)) {
                throw new IllegalStateException("YAML connector is missing id or baseUrl");
            }
        }
        for (AppConfig.McpProxyConfig proxy : config.mcpProxies) {
            if (!AppConfig.notBlank(proxy.id) || (!AppConfig.notBlank(proxy.url) && !AppConfig.notBlank(proxy.command))) {
                throw new IllegalStateException("MCP proxy connector is missing id and url or command");
            }
        }
        requireSecret("grafana", AppConfig.notBlank(config.grafana.url), config.grafana.enabled(), "token");
        requireSecret("jira", AppConfig.notBlank(config.jira.baseUrl), config.jira.enabled(), "email/apiToken");
        requireSecret("confluence", AppConfig.notBlank(config.confluence.baseUrl), config.confluence.enabled(), "email/apiToken");
        requireSecret("zendesk", AppConfig.notBlank(config.zendesk.subdomain) || AppConfig.notBlank(config.zendesk.apiBase),
                config.zendesk.enabled(), "email/apiToken");
        requireSecret("servicenow", AppConfig.notBlank(config.servicenow.url) || AppConfig.notBlank(config.servicenow.instance),
                config.servicenow.enabled(), "token or user/password");
        requireSecret("sentry", AppConfig.notBlank(config.sentry.organization)
                        || (AppConfig.notBlank(config.sentry.apiBase) && !"https://sentry.io".equals(config.sentry.apiBase)),
                config.sentry.enabled(), "authToken and organization");
        requireSecret("datadog", AppConfig.notBlank(config.datadog.apiKey) || AppConfig.notBlank(config.datadog.appKey)
                        || AppConfig.notBlank(config.datadog.apiBase),
                config.datadog.enabled(), "apiKey and appKey");
        requireSecret("pagerduty", AppConfig.notBlank(config.pagerduty.apiBase)
                        && !"https://api.pagerduty.com".equals(config.pagerduty.apiBase),
                config.pagerduty.enabled(), "apiToken");
        requireSecret("opsgenie", AppConfig.notBlank(config.opsgenie.apiBase)
                        && !"https://api.opsgenie.com".equals(config.opsgenie.apiBase),
                config.opsgenie.enabled(), "apiKey");
        requireSecret("slack", AppConfig.notBlank(config.slack.apiBase) && !"https://slack.com".equals(config.slack.apiBase),
                config.slack.enabled(), "botToken");
        String provider = config.kb.embeddingProvider == null ? "" : config.kb.embeddingProvider.trim().toLowerCase();
        java.util.Set<String> embeddings = java.util.Set.of(
                "hash", "local", "openai", "openai-compatible", "azure", "azure-openai", "ollama", "bedrock",
                "gemini", "vertex", "vertex-ai", "cohere", "voyage", "voyageai", "mistral", "jina",
                "bge-m3", "multilingual-e5", "multilingual-e5-small", "multilingual-e5-base",
                "local-bge-m3", "local-multilingual-e5");
        if (!provider.isBlank() && !embeddings.contains(provider)) {
            throw new IllegalStateException("Unknown embedding provider: " + config.kb.embeddingProvider);
        }
        requireEmbeddingSecret(config);
    }

    private static void requireSecret(String name, boolean configured, boolean enabled, String missing) {
        if (configured && !enabled) {
            throw new IllegalStateException(name + " is missing " + missing);
        }
    }

    private static void requireEmbeddingSecret(AppConfig config) {
        String provider = config.kb.embeddingProvider == null ? "" : config.kb.embeddingProvider.trim().toLowerCase();
        switch (provider) {
            case "openai", "openai-compatible" -> {
                if (!AppConfig.notBlank(config.kb.openaiApiKey) && AppConfig.notBlank(config.kb.openaiBaseUrl)
                        && !config.kb.openaiBaseUrl.contains("api.openai.com")) {
                    throw new IllegalStateException("openai embeddings are missing apiKey");
                }
            }
            case "azure", "azure-openai" -> {
                if (!AppConfig.notBlank(config.kb.azureOpenai.endpoint) || !AppConfig.notBlank(config.kb.azureOpenai.deployment)
                        || (!AppConfig.notBlank(config.kb.azureOpenai.apiKey) && !AppConfig.notBlank(config.kb.azureOpenai.entraToken))) {
                    throw new IllegalStateException("azure-openai embeddings are missing endpoint, deployment, or apiKey");
                }
            }
            case "gemini" -> {
                if (!AppConfig.notBlank(config.kb.gemini.apiKey)) {
                    throw new IllegalStateException("gemini embeddings are missing apiKey");
                }
            }
            case "vertex", "vertex-ai" -> {
                if (!AppConfig.notBlank(config.kb.vertex.project) || !AppConfig.notBlank(config.kb.vertex.accessToken)) {
                    throw new IllegalStateException("vertex embeddings are missing project or accessToken");
                }
            }
            case "cohere" -> {
                if (!AppConfig.notBlank(config.kb.cohere.apiKey)) {
                    throw new IllegalStateException("cohere embeddings are missing apiKey");
                }
            }
            case "voyage", "voyageai" -> {
                if (!AppConfig.notBlank(config.kb.voyage.apiKey)) {
                    throw new IllegalStateException("voyage embeddings are missing apiKey");
                }
            }
            case "mistral" -> {
                if (!AppConfig.notBlank(config.kb.mistral.apiKey)) {
                    throw new IllegalStateException("mistral embeddings are missing apiKey");
                }
            }
            case "jina" -> {
                if (!AppConfig.notBlank(config.kb.jina.apiKey)) {
                    throw new IllegalStateException("jina embeddings are missing apiKey");
                }
            }
            case "bedrock" -> {
                if (!AppConfig.notBlank(config.kb.bedrock.accessKey) || !AppConfig.notBlank(config.kb.bedrock.secretKey)) {
                    throw new IllegalStateException("bedrock embeddings are missing accessKey or secretKey");
                }
            }
            default -> {
            }
        }
    }

    @SuppressWarnings("unchecked")
    static void applyV050Yaml(AppConfig config, Map<String, Object> map) {
        if (map.get("webhooks") instanceof Map<?, ?> webhooks) {
            Map<String, Object> c = (Map<String, Object>) webhooks;
            config.webhooks.enabled = bool(c.get("enabled"), config.webhooks.enabled);
            config.webhooks.allowUnsigned = bool(c.get("allowUnsigned"), config.webhooks.allowUnsigned);
            config.webhooks.queueCapacity = integer(c.get("queueCapacity"), config.webhooks.queueCapacity);
            config.webhooks.maxConcurrent = integer(c.get("maxConcurrent"), config.webhooks.maxConcurrent);
            config.webhooks.orderWaitMs = integer(c.get("orderWaitMs"), config.webhooks.orderWaitMs);
            config.webhooks.pagerdutySecret = str(c.get("pagerdutySecret"), config.webhooks.pagerdutySecret);
            config.webhooks.opsgenieSecret = str(c.get("opsgenieSecret"), config.webhooks.opsgenieSecret);
            config.webhooks.alertmanagerSecret = str(c.get("alertmanagerSecret"), config.webhooks.alertmanagerSecret);
            config.webhooks.grafanaSecret = str(c.get("grafanaSecret"), config.webhooks.grafanaSecret);
            config.webhooks.datadogSecret = str(c.get("datadogSecret"), config.webhooks.datadogSecret);
            if (c.get("serviceTeams") instanceof Map<?, ?> teams) {
                config.webhooks.serviceTeams = new LinkedHashMap<>();
                teams.forEach((k, v) -> config.webhooks.serviceTeams.put(String.valueOf(k), String.valueOf(v)));
            }
            if (c.get("autoPost") instanceof Map<?, ?> auto) {
                Map<String, Object> a = (Map<String, Object>) auto;
                config.webhooks.autoPost.slack = bool(a.get("slack"), config.webhooks.autoPost.slack);
                config.webhooks.autoPost.ticket = bool(a.get("ticket"), config.webhooks.autoPost.ticket);
                config.webhooks.autoPost.confluence = bool(a.get("confluence"), config.webhooks.autoPost.confluence);
                config.webhooks.autoPost.slackChannel = str(a.get("slackChannel"), config.webhooks.autoPost.slackChannel);
                config.webhooks.autoPost.ticketId = str(a.get("ticketId"), config.webhooks.autoPost.ticketId);
                config.webhooks.autoPost.ticketProvider = str(a.get("ticketProvider"), config.webhooks.autoPost.ticketProvider);
                config.webhooks.autoPost.confluenceTarget = str(a.get("confluenceTarget"), config.webhooks.autoPost.confluenceTarget);
            }
        }
        if (map.get("llm") instanceof Map<?, ?> llm) {
            Map<String, Object> c = (Map<String, Object>) llm;
            config.llm.provider = str(c.get("provider"), config.llm.provider);
            config.llm.model = str(c.get("model"), config.llm.model);
            config.llm.apiKey = str(c.get("apiKey"), config.llm.apiKey);
            config.llm.baseUrl = str(c.get("baseUrl"), config.llm.baseUrl);
            config.llm.maxToolCalls = integer(c.get("maxToolCalls"), config.llm.maxToolCalls);
            config.llm.maxTokens = integer(c.get("maxTokens"), config.llm.maxTokens);
            config.llm.maxMillis = integer(c.get("maxMillis"), config.llm.maxMillis);
            config.llm.azureEndpoint = str(c.get("azureEndpoint"), config.llm.azureEndpoint);
            config.llm.azureDeployment = str(c.get("azureDeployment"), config.llm.azureDeployment);
            config.llm.azureApiVersion = str(c.get("azureApiVersion"), config.llm.azureApiVersion);
            config.llm.azureApiKey = str(c.get("azureApiKey"), config.llm.azureApiKey);
            config.llm.bedrockRegion = str(c.get("bedrockRegion"), config.llm.bedrockRegion);
            config.llm.bedrockAccessKey = str(c.get("bedrockAccessKey"), config.llm.bedrockAccessKey);
            config.llm.bedrockSecretKey = str(c.get("bedrockSecretKey"), config.llm.bedrockSecretKey);
            config.llm.bedrockSessionToken = str(c.get("bedrockSessionToken"), config.llm.bedrockSessionToken);
            config.llm.bedrockEndpoint = str(c.get("bedrockEndpoint"), config.llm.bedrockEndpoint);
            config.llm.anthropicVersion = str(c.get("anthropicVersion"), config.llm.anthropicVersion);
            config.llm.geminiApiKey = str(c.get("geminiApiKey"), config.llm.geminiApiKey);
            config.llm.vertexProject = str(c.get("vertexProject"), config.llm.vertexProject);
            config.llm.vertexLocation = str(c.get("vertexLocation"), config.llm.vertexLocation);
            config.llm.vertexAccessToken = str(c.get("vertexAccessToken"), config.llm.vertexAccessToken);
            config.llm.ollamaUrl = str(c.get("ollamaUrl"), config.llm.ollamaUrl);
        }
        if (map.get("topology") instanceof Map<?, ?> topology) {
            Map<String, Object> c = (Map<String, Object>) topology;
            config.topology.store = str(c.get("store"), config.topology.store);
            config.topology.overrides = str(c.get("overrides"), config.topology.overrides);
            config.topology.lookbackMinutes = integer(c.get("lookbackMinutes"), config.topology.lookbackMinutes);
            if (c.get("serviceTeams") instanceof Map<?, ?> teams) {
                config.topology.serviceTeams = new LinkedHashMap<>();
                teams.forEach((k, v) -> config.topology.serviceTeams.put(String.valueOf(k), String.valueOf(v)));
            }
        }
        if (map.get("memory") instanceof Map<?, ?> memory) {
            Map<String, Object> c = (Map<String, Object>) memory;
            config.memory.store = str(c.get("store"), config.memory.store);
            config.memory.retentionDays = integer(c.get("retentionDays"), config.memory.retentionDays);
            if (c.get("defaultAllowedTeams") instanceof List<?> teams) {
                config.memory.defaultAllowedTeams = new ArrayList<>();
                for (Object team : teams) {
                    config.memory.defaultAllowedTeams.add(String.valueOf(team));
                }
            }
        }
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

    @SuppressWarnings("unchecked")
    static void applyV060Yaml(AppConfig config, Map<String, Object> map) {
        if (map.get("console") instanceof Map<?, ?> console) {
            Map<String, Object> c = (Map<String, Object>) console;
            config.console.enabled = bool(c.get("enabled"), config.console.enabled);
            config.console.store = str(c.get("store"), config.console.store);
        }
        if (map.get("bot") instanceof Map<?, ?> bot) {
            Map<String, Object> c = (Map<String, Object>) bot;
            config.bot.enabled = bool(c.get("enabled"), config.bot.enabled);
            config.bot.createChannels = bool(c.get("createChannels"), config.bot.createChannels);
            config.bot.postUpdates = bool(c.get("postUpdates"), config.bot.postUpdates);
            config.bot.slackApiBase = str(c.get("slackApiBase"), config.bot.slackApiBase);
            config.bot.teamsApiBase = str(c.get("teamsApiBase"), config.bot.teamsApiBase);
            config.bot.teamsTeamId = str(c.get("teamsTeamId"), config.bot.teamsTeamId);
        }
        if (map.get("postmortem") instanceof Map<?, ?> postmortem) {
            Map<String, Object> c = (Map<String, Object>) postmortem;
            config.postmortem.templatesDir = str(c.get("templatesDir"), config.postmortem.templatesDir);
            config.postmortem.defaultTemplate = str(c.get("defaultTemplate"), config.postmortem.defaultTemplate);
        }
    }

    private static String str(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String s = String.valueOf(value);
        return s.isBlank() ? fallback : s;
    }
}
