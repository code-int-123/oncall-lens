package io.opsbridge.connector.confluence;

import io.opsbridge.config.AppConfig;
import io.opsbridge.connector.Capability;
import io.opsbridge.connector.ConnectorSupport;
import io.opsbridge.connector.OpsConnector;
import io.opsbridge.http.JsonHttp;
import io.opsbridge.json.Jsons;
import io.opsbridge.model.Models.KbDocument;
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
    @Override public Set<Capability> capabilities() { return EnumSet.of(Capability.KNOWLEDGE); }

    private Map<String, String> headers() {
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
        JsonNode root = http.get(url, headers());
        List<KbDocument> docs = new ArrayList<>();
        for (JsonNode node : Jsons.array(root, "results")) {
            String html = node.path("body").path("storage").path("value").asString("");
            docs.add(new KbDocument(
                    Jsons.text(node, "id"),
                    id(),
                    Jsons.text(node, "title"),
                    ConnectorSupport.trimSlash(config.baseUrl) + "/wiki" + node.path("_links").path("webui").asString(""),
                    stripHtml(html)
            ));
        }
        return docs;
    }

    static String stripHtml(String html) {
        if (html == null) {
            return "";
        }
        return html.replaceAll("(?s)<[^>]*>", " ").replaceAll("\\s+", " ").trim();
    }
}
