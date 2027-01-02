package io.oncalllens.config;

import io.oncalllens.change.ChangeRegistry;
import io.oncalllens.change.KubernetesChangeSource;
import io.oncalllens.connector.ConnectorRegistry;
import io.oncalllens.connector.plugin.GuardedConnector;
import io.oncalllens.connector.plugin.LoadedPlugin;
import io.oncalllens.http.ConnectorException;
import io.oncalllens.http.JdkHttpTransport;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.metrics.MetricsRegistry;
import io.oncalllens.security.OAuthRefreshService;
import io.oncalllens.security.SecretRedactor;
import io.oncalllens.security.TokenVault;

import javax.net.ssl.SSLException;
import java.io.PrintStream;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

/** Tests every configured source with a small read-only request, so setup mistakes show before an incident. */
public final class ConfigCheck {
    private static final long PROBE_TIMEOUT_SECONDS = 90;

    enum Status { OK, FAIL, SKIP }

    record Row(String name, Status status, String detail) {}

    private ConfigCheck() {}

    /** Prints the result and returns the exit code: 0 when everything configured works, otherwise 1. */
    public static int run(Path configPath, boolean demo, SecretRedactor redactor, PrintStream out) {
        Path path = ConfigLoader.resolvePath(configPath);
        if (path != null && !Files.exists(path)) {
            out.println("FAIL  config file not found: " + path);
            return 1;
        }
        out.println("Config: " + (path == null ? "environment variables only" : path));
        List<Row> rows;
        try {
            AppConfig config = ConfigLoader.load(configPath, demo, redactor);
            if (config.demo) {
                out.println("OK    demo mode uses invented data, so there is nothing to connect to");
                return 0;
            }
            JsonHttp http = new JsonHttp(
                    new JdkHttpTransport(redactor, JdkHttpTransport.configuredSslContext(), false), redactor);
            rows = check(config, http, redactor);
        } catch (Exception e) {
            out.println("FAIL  " + redactor.redact(String.valueOf(e.getMessage())));
            return 1;
        }
        if (rows.isEmpty()) {
            out.println("FAIL  no connectors are configured");
            return 1;
        }
        int width = rows.stream().mapToInt(row -> row.name().length()).max().orElse(0);
        for (Row row : rows) {
            out.printf("%-4s  %-" + width + "s  %s%n", row.status(), row.name(), redactor.redact(row.detail()));
        }
        long ok = count(rows, Status.OK);
        long failed = count(rows, Status.FAIL);
        out.printf("%d ok, %d failed, %d not tested%n", ok, failed, count(rows, Status.SKIP));
        return failed == 0 ? 0 : 1;
    }

    static List<Row> check(AppConfig config, JsonHttp http, SecretRedactor redactor) throws Exception {
        List<Row> rows = new ArrayList<>(incomplete(config));
        List<Map.Entry<String, Runnable>> probes = new ArrayList<>();
        if (Stream.of(config.pagerduty.oauth, config.jira.oauth, config.confluence.oauth, config.zendesk.oauth,
                config.slack.oauth).anyMatch(AppConfig.OAuthApp::enabled)) {
            Files.createDirectories(config.dataDir);
            try (TokenVault vault = new TokenVault(config)) {
                new OAuthRefreshService(config, http, vault).refreshAll();
            } catch (RuntimeException e) {
                rows.add(new Row("oauth", Status.FAIL, describe(e)));
            }
        }
        try (ConnectorRegistry registry = new ConnectorRegistry(config, http, Clock.systemUTC())) {
            for (LoadedPlugin plugin : registry.plugins()) {
                if (plugin.connectors().isEmpty()) {
                    rows.add(new Row(plugin.jar().isBlank() ? plugin.provider() : plugin.jar(), Status.FAIL,
                            plugin.status() + ": " + plugin.detail()));
                }
            }
            registry.all().forEach(connector -> {
                if (connector instanceof GuardedConnector && !connector.enabled()) {
                    rows.add(new Row(connector.id(), Status.SKIP, "disabled"));
                } else {
                    probes.add(Map.entry(connector.id(), connector::probe));
                }
            });
            ChangeRegistry changes = new ChangeRegistry(config, http, Clock.systemUTC(), redactor);
            changes.changeSources().forEach(source -> probes.add(Map.entry(source.name(), source::probe)));
            changes.traceSources().forEach(source -> probes.add(Map.entry(source.name(), source::probe)));
            new MetricsRegistry(config, http, Clock.systemUTC()).all()
                    .forEach(source -> probes.add(Map.entry("metrics/" + source.name(), source::probe)));
            for (String name : config.connectors) {
                if (!"demo".equalsIgnoreCase(name.trim()) && registry.find(name.trim()).isEmpty()
                        && rows.stream().noneMatch(row -> row.name().equalsIgnoreCase(name.trim()))) {
                    rows.add(new Row(name.trim(), Status.FAIL, "listed under connectors but has no credentials"));
                }
            }
            rows.addAll(probe(probes));
        }
        return rows;
    }

    private static List<Row> probe(List<Map.Entry<String, Runnable>> probes) {
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        try {
            List<Map.Entry<String, Future<?>>> running = new ArrayList<>();
            probes.forEach(probe -> running.add(Map.entry(probe.getKey(), pool.submit(probe.getValue()))));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(PROBE_TIMEOUT_SECONDS);
            List<Row> rows = new ArrayList<>();
            running.forEach(probe -> rows.add(result(probe.getKey(), probe.getValue(), deadline)));
            return rows;
        } finally {
            pool.shutdownNow();
        }
    }

    private static Row result(String name, Future<?> future, long deadline) {
        try {
            future.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            return new Row(name, Status.OK, "connected");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof UnsupportedOperationException) {
                return new Row(name, Status.SKIP, "settings are present, but it has no connection test");
            }
            return new Row(name, Status.FAIL, describe(e.getCause()));
        } catch (TimeoutException e) {
            return new Row(name, Status.FAIL, "no answer within " + PROBE_TIMEOUT_SECONDS + " seconds");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Row(name, Status.FAIL, "interrupted");
        }
    }

    /** Sources that the server would leave out without a message because a setting is missing. */
    private static List<Row> incomplete(AppConfig c) {
        List<Row> rows = new ArrayList<>();
        incomplete(rows, "pagerduty", c.pagerduty.enabled(), oauth(c.pagerduty.oauth));
        incomplete(rows, "sentry", c.sentry.enabled(), "authToken", c.sentry.authToken, "organization", c.sentry.organization);
        incomplete(rows, "grafana", c.grafana.enabled(), "url", c.grafana.url, "token", c.grafana.token);
        incomplete(rows, "jira", c.jira.enabled(), account("baseUrl", c.jira.baseUrl, c.jira.email, c.jira.apiToken, c.jira.oauth));
        incomplete(rows, "zendesk", c.zendesk.enabled(),
                account("subdomain", c.zendesk.subdomain, c.zendesk.email, c.zendesk.apiToken, c.zendesk.oauth));
        incomplete(rows, "slack", c.slack.enabled(), oauth(c.slack.oauth));
        incomplete(rows, "confluence", c.confluence.enabled(),
                account("baseUrl", c.confluence.baseUrl, c.confluence.email, c.confluence.apiToken, c.confluence.oauth));
        incomplete(rows, "servicenow", c.servicenow.enabled(), AppConfig.notBlank(c.servicenow.token)
                ? new String[]{"url", c.servicenow.resolvedUrl(), "token", c.servicenow.token}
                : new String[]{"url", c.servicenow.resolvedUrl(), "user", c.servicenow.user, "password", c.servicenow.password});
        String repos = c.github.repos.isEmpty() ? c.github.repo : String.join(",", c.github.repos);
        incomplete(rows, "github", AppConfig.notBlank(c.github.token) && AppConfig.notBlank(c.github.owner) && AppConfig.notBlank(repos),
                "token", c.github.token, "owner", c.github.owner, "repo", repos);
        incomplete(rows, "argocd", false, "url", c.argocd.url, "token", c.argocd.token);
        incomplete(rows, "cloudtrail", false, "accessKey", c.cloudtrail.accessKey, "secretKey", c.cloudtrail.secretKey);
        incomplete(rows, "azure-activity", false, "subscriptionId", c.azureActivity.subscriptionId,
                "accessToken", c.azureActivity.accessToken);
        if (AppConfig.notBlank(c.kubernetes.server) || AppConfig.notBlank(c.kubernetes.token)
                || AppConfig.notBlank(c.kubernetes.kubeconfig)) {
            try {
                if (!new KubernetesChangeSource(c.kubernetes, null).enabled()) {
                    KubernetesChangeSource.resolve(c.kubernetes);
                    rows.add(new Row("kubernetes", Status.FAIL,
                            "needs server and token, or a kubeconfig whose current user has a token"));
                }
            } catch (RuntimeException e) {
                rows.add(new Row("kubernetes", Status.FAIL, e.getMessage()));
            }
        }
        for (AppConfig.MetricsSourceConfig source : c.metricsSources) {
            // The example file ships sources with a blank url, which means they are not in use.
            if (!AppConfig.notBlank(source.url)) {
                continue;
            }
            String name = "metrics/" + (AppConfig.notBlank(source.name) ? source.name : source.url);
            if (!source.enabled()) {
                rows.add(new Row(name, Status.FAIL, "incomplete: needs name, type, and url, and a token for influxdb"));
            } else if (!MetricsRegistry.supports(source.type)) {
                rows.add(new Row(name, Status.FAIL, "unknown type: " + source.type));
            }
        }
        return rows;
    }

    private static String[] account(String address, String url, String email, String token, AppConfig.OAuthApp oauth) {
        boolean usesOauth = Stream.of(oauth.clientId, oauth.clientSecret, oauth.refreshToken).anyMatch(AppConfig::notBlank);
        return usesOauth
                ? Stream.concat(Stream.of(address, url), Stream.of(oauth(oauth))).toArray(String[]::new)
                : new String[]{address, url, "email", email, "apiToken", token};
    }

    private static String[] oauth(AppConfig.OAuthApp oauth) {
        return new String[]{"oauth.clientId", oauth.clientId, "oauth.clientSecret", oauth.clientSecret,
                "oauth.refreshToken", oauth.refreshToken};
    }

    private static void incomplete(List<Row> rows, String name, boolean enabled, String... settings) {
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < settings.length; i += 2) {
            if (!AppConfig.notBlank(settings[i + 1])) {
                missing.add(settings[i]);
            }
        }
        if (!enabled && !missing.isEmpty() && missing.size() < settings.length / 2) {
            rows.add(new Row(name, Status.FAIL, "incomplete: missing " + String.join(", ", missing)));
        }
    }

    static String describe(Throwable error) {
        int status = error instanceof ConnectorException e ? e.status() : 0;
        String message = String.valueOf(error.getMessage());
        String hint = switch (status) {
            case 0 -> network(error);
            case 401 -> "the credentials were rejected";
            case 403 -> "the credentials lack permission";
            case 404 -> "not found, so check the address and any organization, repository, or data source id";
            case 429 -> "rate limited, so try again later";
            default -> "";
        };
        return hint.isEmpty() ? message : hint + " (" + message + ")";
    }

    private static String network(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnknownHostException || cause instanceof UnresolvedAddressException) {
                return "the host name does not resolve";
            }
            if (cause instanceof HttpTimeoutException) {
                return "the server did not answer in time";
            }
            if (cause instanceof SSLException) {
                return "the TLS certificate was not accepted, so check ONCALL_LENS_CA_BUNDLE";
            }
            if (cause instanceof ConnectException && !(cause.getCause() instanceof ConnectException)
                    && !(cause.getCause() instanceof UnresolvedAddressException)) {
                return "could not connect to the server";
            }
        }
        return String.valueOf(error.getMessage()).startsWith("Failed to parse JSON")
                ? "the address answered with something other than JSON, so check the base URL" : "";
    }

    private static long count(List<Row> rows, Status status) {
        return rows.stream().filter(row -> row.status() == status).count();
    }
}
