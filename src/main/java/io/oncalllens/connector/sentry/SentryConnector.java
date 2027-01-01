package io.oncalllens.connector.sentry;

import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.Capability;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.connector.Filters;
import io.oncalllens.connector.OpsConnector;
import io.oncalllens.connector.Queries;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.model.Models.ErrorIssue;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class SentryConnector implements OpsConnector {
    private final AppConfig.Sentry config;
    private final JsonHttp http;

    public SentryConnector(AppConfig.Sentry config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String id() { return "sentry"; }
    @Override public String displayName() { return "Sentry"; }
    @Override public boolean enabled() { return config.enabled(); }
    @Override public Set<Capability> capabilities() { return EnumSet.of(Capability.ERRORS); }

    @Override
    public List<ErrorIssue> recentErrors(Queries.ErrorQuery query) {
        String q = "is:unresolved";
        if (query != null && query.service() != null && !query.service().isBlank()) {
            q += " " + query.service();
        }
        String url = ConnectorSupport.trimSlash(config.apiBase) + "/api/0/organizations/" + JsonHttp.enc(config.organization)
                + "/issues/?query=" + JsonHttp.enc(q) + "&limit=50";
        JsonNode root = http.get(url, ConnectorSupport.bearer(config.authToken));
        List<ErrorIssue> issues = new ArrayList<>();
        Iterable<JsonNode> nodes = root.isArray() ? root : Jsons.array(root, "issues");
        for (JsonNode node : nodes) {
            ErrorIssue issue = new ErrorIssue(
                    Jsons.text(node, "id", Jsons.text(node, "shortId")),
                    id(),
                    Jsons.text(node, "title"),
                    node.path("project").path("slug").asString(""),
                    Jsons.text(node, "culprit"),
                    node.path("count").asInt(0),
                    ConnectorSupport.parseInstant(Jsons.text(node, "lastSeen")),
                    Jsons.text(node, "permalink"),
                    Jsons.text(node, "metadata")
            );
            if (query == null || Filters.serviceMatches(issue.service() + " " + issue.title() + " " + issue.culprit(), query.service())) {
                if (query == null || Filters.inWindow(issue.lastSeen(), query.since(), query.until())) {
                    issues.add(issue);
                }
            }
        }
        return issues;
    }
}
