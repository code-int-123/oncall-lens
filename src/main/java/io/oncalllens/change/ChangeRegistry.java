package io.oncalllens.change;

import io.oncalllens.change.ChangeModels.ChangeRecord;
import io.oncalllens.change.ChangeModels.TraceDetail;
import io.oncalllens.change.ChangeModels.TraceSummary;
import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.security.SecretRedactor;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class ChangeRegistry {
    private final List<ChangeSource> changeSources = new ArrayList<>();
    private final List<TraceSource> traceSources = new ArrayList<>();

    public ChangeRegistry(AppConfig config, JsonHttp http, Clock clock) {
        this(config, http, clock, new SecretRedactor());
    }

    public ChangeRegistry(AppConfig config, JsonHttp http, Clock clock, SecretRedactor redactor) {
        if (config.demo) {
            changeSources.add(new DemoChangeSource(clock));
            traceSources.add(new DemoTraceSource(clock));
            return;
        }
        JsonHttp kubeHttp = http;
        try {
            KubeConfig kube = KubernetesChangeSource.resolve(config.kubernetes);
            if (kube != null) {
                kubeHttp = KubeHttp.create(kube, redactor == null ? new SecretRedactor() : redactor);
            }
        } catch (RuntimeException ignored) {
            kubeHttp = http;
        }
        addChange(new KubernetesChangeSource(config.kubernetes, kubeHttp == null ? http : kubeHttp));
        addChange(new GitHubChangeSource(config.github, http));
        addChange(new ArgoCdChangeSource(config.argocd, http));
        addChange(new CloudTrailChangeSource(config.cloudtrail, http));
        addChange(new AzureActivityChangeSource(config.azureActivity, http));
        addTrace(new TempoTraceSource(config.tempo, http));
        addTrace(new JaegerTraceSource(config.jaeger, http));
    }

    public List<ChangeRecord> changes(String service, Instant since, Instant until, List<String> errors) {
        List<ChangeRecord> out = new ArrayList<>();
        for (ChangeSource source : changeSources) {
            try {
                out.addAll(source.changes(service, since, until));
            } catch (RuntimeException e) {
                if (errors != null) {
                    errors.add(source.name() + ": " + e.getMessage());
                }
            }
        }
        out.sort((a, b) -> {
            if (a.at() == null && b.at() == null) {
                return 0;
            }
            if (a.at() == null) {
                return 1;
            }
            if (b.at() == null) {
                return -1;
            }
            return a.at().compareTo(b.at());
        });
        return out;
    }

    public List<TraceSummary> traces(String service, String query, Instant since, Instant until, int limit, List<String> errors) {
        List<TraceSummary> out = new ArrayList<>();
        for (TraceSource source : traceSources) {
            try {
                out.addAll(source.search(service, query, since, until, limit));
            } catch (RuntimeException e) {
                if (errors != null) {
                    errors.add(source.name() + ": " + e.getMessage());
                }
            }
        }
        return out;
    }

    public Optional<TraceDetail> trace(String traceId, List<String> errors) {
        for (TraceSource source : traceSources) {
            try {
                Optional<TraceDetail> found = source.get(traceId);
                if (found.isPresent()) {
                    return found;
                }
            } catch (RuntimeException e) {
                if (errors != null) {
                    errors.add(source.name() + ": " + e.getMessage());
                }
            }
        }
        return Optional.empty();
    }

    public List<Map<String, Object>> statuses() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ChangeSource source : changeSources) {
            out.add(status(source.name(), source.type(), source.enabled(), "changes"));
        }
        for (TraceSource source : traceSources) {
            out.add(status(source.name(), source.type(), source.enabled(), "traces"));
        }
        return out;
    }

    public List<ChangeSource> changeSources() {
        return List.copyOf(changeSources);
    }

    public List<TraceSource> traceSources() {
        return List.copyOf(traceSources);
    }

    private void addChange(ChangeSource source) {
        if (source.enabled()) {
            changeSources.add(source);
        }
    }

    private void addTrace(TraceSource source) {
        if (source.enabled()) {
            traceSources.add(source);
        }
    }

    private static Map<String, Object> status(String name, String type, boolean enabled, String kind) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", name);
        map.put("type", type);
        map.put("kind", kind);
        map.put("enabled", enabled);
        return map;
    }
}
