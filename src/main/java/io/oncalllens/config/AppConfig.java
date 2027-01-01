package io.oncalllens.config;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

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

    public static final class Kb {
        public List<String> paths = new ArrayList<>(List.of("demo/kb"));
        public String store = "data/kb.sqlite";
        public String embeddingProvider = "local";
        public String openaiBaseUrl = "https://api.openai.com/v1";
        public String openaiApiKey = "";
        public String openaiModel = "text-embedding-3-small";
        public boolean ingestOnStart = true;
        public boolean includeConfluence = true;
    }

    public static final class PagerDuty {
        public String apiToken = "";
        public String apiBase = "https://api.pagerduty.com";
        public boolean enabled() { return notBlank(apiToken); }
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
        public boolean enabled() { return notBlank(apiKey) && notBlank(appKey); }
        public String apiBase() { return "https://api." + site; }
    }

    public static final class Jira {
        public String baseUrl = "";
        public String email = "";
        public String apiToken = "";
        public boolean enabled() { return notBlank(baseUrl) && notBlank(email) && notBlank(apiToken); }
    }

    public static final class Zendesk {
        public String subdomain = "";
        public String email = "";
        public String apiToken = "";
        public boolean enabled() { return notBlank(subdomain) && notBlank(email) && notBlank(apiToken); }
        public String apiBase() { return "https://" + subdomain + ".zendesk.com"; }
    }

    public static final class Slack {
        public String botToken = "";
        public boolean enabled() { return notBlank(botToken); }
    }

    public static final class Confluence {
        public String baseUrl = "";
        public String email = "";
        public String apiToken = "";
        public String spaceKey = "";
        public boolean enabled() { return notBlank(baseUrl) && notBlank(email) && notBlank(apiToken); }
    }

    public static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
