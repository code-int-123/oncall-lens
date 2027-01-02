package io.oncalllens.config;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AppConfig {
    public boolean demo;
    public boolean writesEnabled;
    public String transport = "stdio";
    public String httpHost = "127.0.0.1";
    public int httpPort = 8080;
    public Path dataDir = Path.of("data");
    public Kb kb = new Kb();
    public PagerDuty pagerduty = new PagerDuty();
    public Opsgenie opsgenie = new Opsgenie();
    public Sentry sentry = new Sentry();
    public Grafana grafana = new Grafana();
    public Datadog datadog = new Datadog();
    public Jira jira = new Jira();
    public Zendesk zendesk = new Zendesk();
    public Slack slack = new Slack();
    public Confluence confluence = new Confluence();
    public ServiceNow servicenow = new ServiceNow();
    public List<MetricsSourceConfig> metricsSources = new ArrayList<>();
    public Report report = new Report();
    public Kubernetes kubernetes = new Kubernetes();
    public GitHub github = new GitHub();
    public ArgoCd argocd = new ArgoCd();
    public CloudTrail cloudtrail = new CloudTrail();
    public AzureActivity azureActivity = new AzureActivity();
    public Tempo tempo = new Tempo();
    public Jaeger jaeger = new Jaeger();
    public Security security = new Security();
    public Plugins plugins = new Plugins();
    public List<HttpConnectorConfig> httpConnectors = new ArrayList<>();
    public List<McpProxyConfig> mcpProxies = new ArrayList<>();
    public List<String> connectors = new ArrayList<>();
    public Webhooks webhooks = new Webhooks();
    public Llm llm = new Llm();
    public Topology topology = new Topology();
    public IncidentMemory memory = new IncidentMemory();
    public Console console = new Console();
    public Bot bot = new Bot();
    public Postmortem postmortem = new Postmortem();

    public static final class Kb {
        public List<String> paths = new ArrayList<>(List.of("demo/kb"));
        public String store = "data/kb.sqlite";
        public String storage = "sqlite";
        public String postgresUrl = "";
        public String postgresUser = "";
        public String postgresPassword = "";
        public String embeddingProvider = "local";
        public String openaiBaseUrl = "https://api.openai.com/v1";
        public String openaiApiKey = "";
        public String openaiModel = "text-embedding-3-small";
        public int embeddingBatchSize = 16;
        public int embeddingMaxRetries = 4;
        public int embeddingRetryBackoffMs = 200;
        public String embeddingCacheDir = "";
        public String localModelUrl = "";
        public String localTokenizerUrl = "";
        public AzureOpenAi azureOpenai = new AzureOpenAi();
        public Bedrock bedrock = new Bedrock();
        public Gemini gemini = new Gemini();
        public Vertex vertex = new Vertex();
        public Cohere cohere = new Cohere();
        public Voyage voyage = new Voyage();
        public Mistral mistral = new Mistral();
        public Jina jina = new Jina();
        public Ollama ollama = new Ollama();
        public boolean ingestOnStart = true;
        public boolean includeConfluence = true;
        public java.util.Map<String, java.util.List<String>> spaceTeams = new java.util.LinkedHashMap<>();
        public java.util.List<String> defaultAllowedTeams = new ArrayList<>();
    }

    public static final class AzureOpenAi {
        public String endpoint = "";
        public String deployment = "";
        public String apiVersion = "2024-10-21";
        public String apiKey = "";
        public String entraToken = "";
    }

    public static final class Bedrock {
        public String region = "us-east-1";
        public String model = "amazon.titan-embed-text-v2:0";
        public String accessKey = "";
        public String secretKey = "";
        public String sessionToken = "";
        public String endpoint = "";
    }

    public static final class Gemini {
        public String apiKey = "";
        public String model = "text-embedding-004";
        public String baseUrl = "";
    }

    public static final class Vertex {
        public String project = "";
        public String location = "us-central1";
        public String model = "text-embedding-005";
        public String accessToken = "";
        public String baseUrl = "";
    }

    public static final class Cohere {
        public String apiKey = "";
        public String model = "embed-multilingual-v3.0";
        public String baseUrl = "";
    }

    public static final class Voyage {
        public String apiKey = "";
        public String model = "voyage-3";
        public String baseUrl = "";
    }

    public static final class Mistral {
        public String apiKey = "";
        public String model = "mistral-embed";
        public String baseUrl = "";
    }

    public static final class Jina {
        public String apiKey = "";
        public String model = "jina-embeddings-v3";
        public String baseUrl = "";
    }

    public static final class Ollama {
        public String url = "http://127.0.0.1:11434";
        public String model = "nomic-embed-text";
    }

    public static final class PagerDuty {
        public String apiToken = "";
        public String apiBase = "https://api.pagerduty.com";
        public OAuthApp oauth = new OAuthApp();
        public boolean enabled() { return notBlank(apiToken) || oauth.enabled(); }
    }

    public static final class Opsgenie {
        public String apiKey = "";
        public String apiBase = "https://api.opsgenie.com";
        public boolean enabled() { return notBlank(apiKey); }
    }

    public static final class Sentry {
        public String authToken = "";
        public String organization = "";
        public String apiBase = "https://sentry.io";
        public boolean enabled() { return notBlank(authToken) && notBlank(organization); }
    }

    public static final class Grafana {
        public String url = "";
        public String token = "";
        public String prometheusDatasourceUid = "";
        public String lokiDatasourceUid = "";
        public boolean enabled() { return notBlank(url) && notBlank(token); }
    }

    public static final class Datadog {
        public String apiKey = "";
        public String appKey = "";
        public String site = "datadoghq.com";
        public String apiBase = "";
        public boolean enabled() { return notBlank(apiKey) && notBlank(appKey); }
        public String apiBase() { return notBlank(apiBase) ? apiBase : "https://api." + site; }
    }

    public static final class Jira {
        public String baseUrl = "";
        public String email = "";
        public String apiToken = "";
        public OAuthApp oauth = new OAuthApp();
        public boolean enabled() {
            return notBlank(baseUrl) && ((notBlank(email) && notBlank(apiToken)) || oauth.enabled() || notBlank(oauth.accessToken));
        }
    }

    public static final class Zendesk {
        public String subdomain = "";
        public String email = "";
        public String apiToken = "";
        public String apiBase = "";
        public OAuthApp oauth = new OAuthApp();
        public boolean enabled() {
            return (notBlank(subdomain) || notBlank(apiBase))
                    && ((notBlank(email) && notBlank(apiToken)) || oauth.enabled() || notBlank(oauth.accessToken));
        }
        public String apiBase() { return notBlank(apiBase) ? apiBase : "https://" + subdomain + ".zendesk.com"; }
    }

    public static final class Slack {
        public String botToken = "";
        public String apiBase = "https://slack.com";
        public OAuthApp oauth = new OAuthApp();
        public boolean enabled() { return notBlank(botToken) || oauth.enabled() || notBlank(oauth.accessToken); }
    }

    public static final class Confluence {
        public String baseUrl = "";
        public String email = "";
        public String apiToken = "";
        public String spaceKey = "";
        public OAuthApp oauth = new OAuthApp();
        public boolean enabled() {
            return notBlank(baseUrl) && ((notBlank(email) && notBlank(apiToken)) || oauth.enabled() || notBlank(oauth.accessToken));
        }
    }

    public static final class ServiceNow {
        public String url = "";
        public String instance = "";
        public String token = "";
        public String user = "";
        public String password = "";

        public boolean enabled() {
            return notBlank(resolvedUrl()) && (notBlank(token) || (notBlank(user) && notBlank(password)));
        }

        public String resolvedUrl() {
            if (notBlank(url)) {
                return url;
            }
            if (!notBlank(instance)) {
                return "";
            }
            if (instance.startsWith("http://") || instance.startsWith("https://")) {
                return instance;
            }
            String host = instance.contains(".") ? instance : instance + ".service-now.com";
            return "https://" + host;
        }
    }

    public static final class MetricsSourceConfig {
        public String name = "";
        public String type = "";
        public String url = "";
        public String tenantHeader = "X-Scope-OrgID";
        public String tenant = "";
        public String bearerToken = "";
        public String username = "";
        public String password = "";
        public String token = "";
        public String org = "";
        public String bucket = "";
        public String version = "v2";
        public String database = "";
        public String apiKey = "";
        public String index = "metrics-*";
        public String logIndex = "logs-*";
        public String defaultQuery = "";

        public boolean enabled() {
            if (!notBlank(name) || !notBlank(type) || !notBlank(url)) {
                return false;
            }
            String kind = type.trim().toLowerCase();
            if (kind.startsWith("influx")) {
                return notBlank(token);
            }
            return true;
        }
    }

    public static final class Report {
        public String templatesDir = "";
        public String defaultFormat = "markdown";
    }

    public static final class Kubernetes {
        public String kubeconfig = "";
        public String server = "";
        public String token = "";
        public String namespace = "";
        public boolean insecureSkipTlsVerify;
    }

    public static final class GitHub {
        public String token = "";
        public String owner = "";
        public String repo = "";
        public java.util.List<String> repos = new ArrayList<>();
        public String apiBase = "https://api.github.com";
    }

    public static final class ArgoCd {
        public String url = "";
        public String token = "";
    }

    public static final class CloudTrail {
        public String region = "us-east-1";
        public String accessKey = "";
        public String secretKey = "";
        public String sessionToken = "";
        public String endpoint = "";
    }

    public static final class AzureActivity {
        public String subscriptionId = "";
        public String accessToken = "";
        public String endpoint = "https://management.azure.com";
    }

    public static final class Tempo {
        public String url = "";
        public String token = "";
        public String tenant = "";
        public String tenantHeader = "X-Scope-OrgID";
    }

    public static final class Jaeger {
        public String url = "";
        public String token = "";
    }

    public static final class OAuthApp {
        public String clientId = "";
        public String clientSecret = "";
        public String refreshToken = "";
        public String accessToken = "";
        public String tokenUrl = "";
        public boolean enabled() {
            return notBlank(clientId) && notBlank(clientSecret) && notBlank(refreshToken);
        }
    }

    public static final class Security {
        public Oidc oidc = new Oidc();
        public Pii pii = new Pii();
        public Audit audit = new Audit();
        public Approvals approvals = new Approvals();
        public OAuthStore oauth = new OAuthStore();
        public KbAcl kb = new KbAcl();
    }

    public static final class Oidc {
        public boolean enabled;
        public String issuer = "";
        public String audience = "";
        public String jwksUri = "";
        public String groupsClaim = "groups";
        public java.util.Map<String, String> teamMapping = new java.util.LinkedHashMap<>();
        public java.util.List<String> adminGroups = new ArrayList<>();
    }

    public static final class Pii {
        public Boolean enabled;
        public boolean redactIps;
        public java.util.List<String> extraPatterns = new ArrayList<>();
    }

    public static final class Audit {
        public boolean enabled = true;
        public String storage = "sqlite";
        public String sqlitePath = "data/audit.sqlite";
        public String postgresUrl = "";
        public String postgresUser = "";
        public String postgresPassword = "";
        public String jsonlPath = "";
        public int retentionDays = 0;
    }

    public static final class Approvals {
        public boolean required = true;
        public boolean allowSelfApprove;
        public int expiryMinutes = 15;
    }

    public static final class OAuthStore {
        public String tokenKey = "";
        public String store = "data/oauth.sqlite";
    }

    public static final class KbAcl {
        public boolean enforce = true;
    }

    public static final class Plugins {
        public String directory = "plugins";
        public boolean requirePins;
        public Map<String, String> pins = new LinkedHashMap<>();
        public Map<String, Map<String, String>> config = new LinkedHashMap<>();
    }

    public static final class HttpConnectorConfig {
        public String id = "";
        public String displayName = "";
        public boolean enabled = true;
        public String baseUrl = "";
        public String authType = "none";
        public String token = "";
        public String username = "";
        public String password = "";
        public String headerName = "Authorization";
        public double rateLimitPerSecond;
        public int rateLimitBurst = 5;
        public Pagination pagination = new Pagination();
        public Map<String, Endpoint> endpoints = new LinkedHashMap<>();
    }

    public static final class Pagination {
        public String style = "none";
        public String pageParam = "page";
        public String sizeParam = "per_page";
        public int pageSize = 50;
        public int startPage = 1;
        public String cursorParam = "cursor";
        public String nextCursorPath = "";
        public String offsetParam = "offset";
        public int maxPages = 5;
    }

    public static final class Endpoint {
        public String path = "";
        public String method = "GET";
        public String items = "$";
        public String query = "";
        public Map<String, String> fields = new LinkedHashMap<>();
    }

    public static final class McpProxyConfig {
        public String id = "";
        public String displayName = "";
        public boolean enabled = true;
        public String url = "";
        public String command = "";
        public List<String> args = new ArrayList<>();
        public String token = "";
    }

    public static final class Webhooks {
        public boolean enabled = true;
        public boolean allowUnsigned;
        public int queueCapacity = 256;
        public int maxConcurrent = 4;
        public int orderWaitMs = 200;
        public String pagerdutySecret = "";
        public String opsgenieSecret = "";
        public String alertmanagerSecret = "";
        public String grafanaSecret = "";
        public String datadogSecret = "";
        public AutoPost autoPost = new AutoPost();
        public java.util.Map<String, String> serviceTeams = new java.util.LinkedHashMap<>();

        public String secretFor(String source) {
            if (source == null) {
                return "";
            }
            return switch (source.toLowerCase()) {
                case "pagerduty" -> pagerdutySecret;
                case "opsgenie" -> opsgenieSecret;
                case "alertmanager" -> alertmanagerSecret;
                case "grafana" -> grafanaSecret;
                case "datadog" -> datadogSecret;
                default -> "";
            };
        }
    }

    public static final class AutoPost {
        public boolean slack;
        public boolean ticket;
        public boolean confluence;
        public String slackChannel = "";
        public String ticketId = "";
        public String ticketProvider = "jira";
        public String confluenceTarget = "";
    }

    public static final class Console {
        public boolean enabled = true;
        public String store = "reviews.sqlite";
    }

    public static final class Bot {
        public boolean enabled;
        public boolean createChannels = true;
        public boolean postUpdates = true;
        public String slackApiBase = "";
        public String teamsApiBase = "";
        public String teamsTeamId = "lumen-ops";
    }

    public static final class Postmortem {
        public String templatesDir = "";
        public String defaultTemplate = "postmortem.md";
    }

    public static final class Llm {
        public String provider = "none";
        public String model = "";
        public String apiKey = "";
        public String baseUrl = "";
        public int maxToolCalls = 8;
        public int maxTokens = 4000;
        public int maxMillis = 60_000;
        public String azureEndpoint = "";
        public String azureDeployment = "";
        public String azureApiVersion = "2024-10-21";
        public String azureApiKey = "";
        public String bedrockRegion = "us-east-1";
        public String bedrockAccessKey = "";
        public String bedrockSecretKey = "";
        public String bedrockSessionToken = "";
        public String bedrockEndpoint = "";
        public String anthropicVersion = "2023-06-01";
        public String geminiApiKey = "";
        public String vertexProject = "";
        public String vertexLocation = "us-central1";
        public String vertexAccessToken = "";
        public String ollamaUrl = "http://127.0.0.1:11434";

        public boolean configured() {
            return provider != null && !provider.isBlank() && !"none".equalsIgnoreCase(provider);
        }
    }

    public static final class Topology {
        public String store = "data/topology.sqlite";
        public String overrides = "";
        public int lookbackMinutes = 180;
        public java.util.Map<String, String> serviceTeams = new java.util.LinkedHashMap<>();
    }

    public static final class IncidentMemory {
        public String store = "data/incidents.sqlite";
        public java.util.List<String> defaultAllowedTeams = new java.util.ArrayList<>();
        public int retentionDays = 0;
    }

    public static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
