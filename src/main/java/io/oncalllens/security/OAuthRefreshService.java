package io.oncalllens.security;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public final class OAuthRefreshService {
    private final AppConfig config;
    private final JsonHttp http;
    private final TokenVault vault;

    public OAuthRefreshService(AppConfig config, JsonHttp http, TokenVault vault) {
        this.config = config;
        this.http = http;
        this.vault = vault;
    }

    public void refreshAll() {
        refresh("pagerduty", config.pagerduty.oauth, defaultTokenUrl("pagerduty"));
        refresh("jira", config.jira.oauth, defaultTokenUrl("jira"));
        refresh("confluence", config.confluence.oauth, defaultTokenUrl("confluence"));
        refresh("zendesk", config.zendesk.oauth, zendeskTokenUrl());
        refresh("slack", config.slack.oauth, defaultTokenUrl("slack"));
        applyStored("pagerduty", token -> {
            config.pagerduty.oauth.accessToken = token;
            if (!AppConfig.notBlank(config.pagerduty.apiToken)) {
                config.pagerduty.apiToken = token;
            }
        });
        applyStored("jira", token -> config.jira.oauth.accessToken = token);
        applyStored("confluence", token -> config.confluence.oauth.accessToken = token);
        applyStored("zendesk", token -> config.zendesk.oauth.accessToken = token);
        applyStored("slack", token -> config.slack.botToken = AppConfig.notBlank(token) ? token : config.slack.botToken);
    }

    public Map<String, Object> refresh(String connector, AppConfig.OAuthApp oauth, String tokenUrl) {
        return refresh(connector, oauth, tokenUrl, false);
    }

    public Map<String, Object> refresh(String connector, AppConfig.OAuthApp oauth, String tokenUrl, boolean force) {
        if (oauth == null || !oauth.enabled()) {
            return Map.of("connector", connector, "refreshed", false, "reason", "oauth not configured");
        }
        TokenVault.StoredToken stored = vault.get(connector).orElse(null);
        String refreshToken = stored != null && AppConfig.notBlank(stored.refreshToken()) ? stored.refreshToken() : oauth.refreshToken;
        if (!force && stored != null && AppConfig.notBlank(stored.accessToken()) && !stored.expired()) {
            oauth.accessToken = stored.accessToken();
            return Map.of("connector", connector, "refreshed", false, "reason", "token still valid");
        }
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "refresh_token");
        form.put("refresh_token", refreshToken);
        form.put("client_id", oauth.clientId);
        form.put("client_secret", oauth.clientSecret);
        String url = AppConfig.notBlank(oauth.tokenUrl) ? oauth.tokenUrl : tokenUrl;
        JsonNode root = http.postForm(url, Map.of("Accept", "application/json"), form);
        String access = Jsons.text(root, "access_token");
        if (access.isBlank() && root.path("authed_user").has("access_token")) {
            access = root.path("authed_user").path("access_token").asString("");
        }
        if (access.isBlank()) {
            throw new IllegalStateException("OAuth refresh for " + connector + " returned no access_token");
        }
        String nextRefresh = Jsons.text(root, "refresh_token", refreshToken);
        long expiresIn = root.path("expires_in").asLong(3600);
        Instant expiresAt = Instant.now().plusSeconds(Math.max(60, expiresIn));
        vault.put(connector, access, nextRefresh, expiresAt);
        oauth.accessToken = access;
        oauth.refreshToken = nextRefresh;
        return Map.of("connector", connector, "refreshed", true, "expiresAt", expiresAt.toString());
    }

    private void applyStored(String connector, java.util.function.Consumer<String> setter) {
        vault.get(connector).ifPresent(token -> {
            if (AppConfig.notBlank(token.accessToken())) {
                setter.accept(token.accessToken());
            }
        });
    }

    private String zendeskTokenUrl() {
        if (!AppConfig.notBlank(config.zendesk.subdomain)) {
            return "";
        }
        return config.zendesk.apiBase() + "/oauth/tokens";
    }

    private static String defaultTokenUrl(String connector) {
        return switch (connector) {
            case "pagerduty" -> "https://identity.pagerduty.com/oauth/token";
            case "jira", "confluence" -> "https://auth.atlassian.com/oauth/token";
            case "slack" -> "https://slack.com/api/oauth.v2.access";
            default -> "";
        };
    }
}
