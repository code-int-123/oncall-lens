package io.oncalllens.connector.confluence;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.api.Capability;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.connector.api.model.KbDocument;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ConfluenceConnector implements OpsConnector {
    private final AppConfig.Confluence config;
    private final JsonHttp http;

    public ConfluenceConnector(AppConfig.Confluence config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String id() { return "confluence"; }
    @Override public String displayName() { return "Confluence"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() { return EnumSet.of(Capability.KNOWLEDGE, Capability.WRITE_COMMENT); }

    private Map<String, String> headers() {
        if (AppConfig.notBlank(config.oauth.accessToken)) {
            return Map.of("Authorization", "Bearer " + config.oauth.accessToken);
        }
        return Map.of("Authorization", JsonHttp.basic(config.email, config.apiToken));
    }

    @Override
    public List<KbDocument> fetchKnowledge() {
        String cql = "type=page";
        if (AppConfig.notBlank(config.spaceKey)) {
            cql += " and space=" + config.spaceKey;
        }
        String url = ConnectorSupport.trimSlash(config.baseUrl)
                + "/wiki/rest/api/content/search?limit=50&expand=body.storage,space&cql=" + JsonHttp.enc(cql);
        List<KbDocument> docs = new ArrayList<>();
        for (int page = 0; page < 5 && url != null && !url.isBlank(); page++) {
            JsonNode root = http.get(url, headers());
            for (JsonNode node : Jsons.array(root, "results")) {
                String html = node.path("body").path("storage").path("value").asString("");
                String space = node.path("space").path("key").asString(config.spaceKey);
                docs.add(new KbDocument(
                        Jsons.text(node, "id"),
                        space == null || space.isBlank() ? id() : space,
                        Jsons.text(node, "title"),
                        ConnectorSupport.trimSlash(config.baseUrl) + "/wiki" + node.path("_links").path("webui").asString(""),
                        stripHtml(html)
                ));
            }
            url = ConnectorSupport.absoluteUrl(config.baseUrl, ConnectorSupport.nextLink(root));
        }
        return docs;
    }

    @Override
    public void publishReport(String target, String title, String body) {
        String space = AppConfig.notBlank(target) ? target : config.spaceKey;
        if (!AppConfig.notBlank(space)) {
            throw new IllegalArgumentException("Confluence publish needs a space key in target or confluence.spaceKey");
        }
        String storage = "<pre>" + escape(body) + "</pre>";
        http.post(ConnectorSupport.trimSlash(config.baseUrl) + "/wiki/rest/api/content", headers(), Map.of(
                "type", "page",
                "title", title,
                "space", Map.of("key", space),
                "body", Map.of("storage", Map.of("value", storage, "representation", "storage"))
        ));
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String stripHtml(String html) {
        if (html == null) {
            return "";
        }
        return html.replaceAll("(?s)<[^>]*>", " ").replaceAll("\\s+", " ").trim();
    }

    @Override
    public void probe() {
        String cql = "type=page" + (AppConfig.notBlank(config.spaceKey) ? " and space=" + config.spaceKey : "");
        http.get(ConnectorSupport.trimSlash(config.baseUrl) + "/wiki/rest/api/content/search?limit=1&cql="
                + JsonHttp.enc(cql), headers());
    }
}
