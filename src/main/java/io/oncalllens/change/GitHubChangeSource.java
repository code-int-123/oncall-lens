package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.config.AppConfig;
import io.oncalllens.connector.ConnectorSupport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GitHubChangeSource implements ChangeSource {
    private final AppConfig.GitHub config;
    private final JsonHttp http;

    public GitHubChangeSource(AppConfig.GitHub config, JsonHttp http) {
        this.config = config;
        this.http = http;
    }

    @Override public String name() { return "github"; }
    @Override public String type() { return "github"; }
    @Override public boolean enabled() {
        return AppConfig.notBlank(config.token) && AppConfig.notBlank(config.owner) && !repos().isEmpty();
    }

    @Override
    public List<ChangeRecord> changes(String service, Instant since, Instant until) {
        List<ChangeRecord> out = new ArrayList<>();
        for (String repo : repos()) {
            out.addAll(deployments(repo, service, since, until));
            out.addAll(releases(repo, service, since, until));
            out.addAll(mergedPulls(repo, service, since, until));
            out.addAll(actions(repo, service, since, until));
        }
        return out;
    }

    private List<ChangeRecord> deployments(String repo, String service, Instant since, Instant until) {
        JsonNode root = http.get(base() + "/repos/" + encRepo(repo) + "/deployments?per_page=50", headers());
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode item : asList(root)) {
            Instant at = ChangeSupport.parseTime(Jsons.text(item, "created_at"));
            String env = Jsons.text(item, "environment");
            String ref = Jsons.text(item, "ref");
            String desc = Jsons.text(item, "description");
            if (!ChangeSupport.inWindow(at, since, until) || !ChangeSupport.matches(service, repo, env, ref, desc)) {
                continue;
            }
            out.add(new ChangeRecord(Jsons.text(item, "id"), name(), serviceOr(service, repo), "github_deployment",
                    "GitHub deployment of " + repo + " " + ref + " to " + env
                            + (desc.isBlank() ? "" : ": " + desc),
                    at, item.path("creator").path("login").asString(""),
                    Jsons.text(item, "url")));
        }
        return out;
    }

    private List<ChangeRecord> releases(String repo, String service, Instant since, Instant until) {
        JsonNode root = http.get(base() + "/repos/" + encRepo(repo) + "/releases?per_page=30", headers());
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode item : asList(root)) {
            Instant at = ChangeSupport.parseTime(ChangeSupport.first(Jsons.text(item, "published_at"), Jsons.text(item, "created_at")));
            String tag = Jsons.text(item, "tag_name");
            String title = Jsons.text(item, "name");
            if (!ChangeSupport.inWindow(at, since, until) || !ChangeSupport.matches(service, repo, tag, title)) {
                continue;
            }
            out.add(new ChangeRecord(Jsons.text(item, "id"), name(), serviceOr(service, repo), "github_release",
                    "GitHub release " + repo + " " + tag + (title.isBlank() ? "" : " " + title),
                    at, item.path("author").path("login").asString(""), Jsons.text(item, "html_url")));
        }
        return out;
    }

    private List<ChangeRecord> mergedPulls(String repo, String service, Instant since, Instant until) {
        JsonNode root = http.get(base() + "/repos/" + encRepo(repo) + "/pulls?state=closed&per_page=50&sort=updated&direction=desc",
                headers());
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode item : asList(root)) {
            String mergedAt = Jsons.text(item, "merged_at");
            if (mergedAt.isBlank()) {
                continue;
            }
            Instant at = ChangeSupport.parseTime(mergedAt);
            String title = Jsons.text(item, "title");
            if (!ChangeSupport.inWindow(at, since, until) || !ChangeSupport.matches(service, repo, title, Jsons.text(item, "body"))) {
                continue;
            }
            out.add(new ChangeRecord(Jsons.text(item, "number"), name(), serviceOr(service, repo), "github_pr",
                    "Merged PR #" + Jsons.text(item, "number") + " " + title,
                    at, item.path("user").path("login").asString(""), Jsons.text(item, "html_url")));
        }
        return out;
    }

    private List<ChangeRecord> actions(String repo, String service, Instant since, Instant until) {
        JsonNode root = http.get(base() + "/repos/" + encRepo(repo) + "/actions/runs?per_page=40", headers());
        List<ChangeRecord> out = new ArrayList<>();
        for (JsonNode item : Jsons.array(root, "workflow_runs")) {
            Instant at = ChangeSupport.parseTime(ChangeSupport.first(Jsons.text(item, "updated_at"), Jsons.text(item, "created_at")));
            String workflow = Jsons.text(item, "name");
            String conclusion = Jsons.text(item, "conclusion");
            String branch = Jsons.text(item, "head_branch");
            if (!ChangeSupport.inWindow(at, since, until)
                    || !ChangeSupport.matches(service, repo, workflow, branch, Jsons.text(item, "display_title"))) {
                continue;
            }
            out.add(new ChangeRecord(Jsons.text(item, "id"), name(), serviceOr(service, repo), "github_actions",
                    "Actions " + workflow + " " + Jsons.text(item, "status")
                            + (conclusion.isBlank() ? "" : "/" + conclusion) + " on " + branch,
                    at, item.path("actor").path("login").asString(""), Jsons.text(item, "html_url")));
        }
        return out;
    }

    private Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", "Bearer " + config.token);
        headers.put("Accept", "application/vnd.github+json");
        headers.put("X-GitHub-Api-Version", "2022-11-28");
        return headers;
    }

    private String base() {
        return ConnectorSupport.trimSlash(AppConfig.notBlank(config.apiBase) ? config.apiBase : "https://api.github.com");
    }

    private List<String> repos() {
        List<String> repos = new ArrayList<>();
        if (config.repos != null) {
            for (String repo : config.repos) {
                if (AppConfig.notBlank(repo)) {
                    repos.add(repo.contains("/") ? repo : config.owner + "/" + repo);
                }
            }
        }
        if (repos.isEmpty() && AppConfig.notBlank(config.owner) && AppConfig.notBlank(config.repo)) {
            repos.add(config.owner + "/" + config.repo);
        }
        return repos;
    }

    private static List<JsonNode> asList(JsonNode root) {
        if (root != null && root.isArray()) {
            List<JsonNode> out = new ArrayList<>();
            root.forEach(out::add);
            return out;
        }
        return List.of();
    }

    private static String encRepo(String repo) {
        String[] parts = repo.split("/", 2);
        if (parts.length == 2) {
            return JsonHttp.enc(parts[0]) + "/" + JsonHttp.enc(parts[1]);
        }
        return JsonHttp.enc(repo);
    }

    private static String serviceOr(String service, String fallback) {
        return service == null || service.isBlank() ? fallback : service;
    }

    @Override
    public void probe() {
        for (String repo : repos()) {
            for (String path : List.of("/deployments", "/releases", "/pulls", "/actions/runs")) {
                http.get(base() + "/repos/" + encRepo(repo) + path + "?per_page=1", headers());
            }
        }
    }
}
