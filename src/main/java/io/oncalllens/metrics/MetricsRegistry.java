package io.oncalllens.metrics;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.metrics.MetricsModels.SourceStatus;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class MetricsRegistry {
    private final List<MetricsSource> sources = new ArrayList<>();

    public MetricsRegistry(AppConfig config, JsonHttp http, Clock clock) {
        if (config.demo) {
            sources.add(new DemoMetricsSource(clock));
            return;
        }
        for (AppConfig.MetricsSourceConfig source : config.metricsSources) {
            MetricsSource created = create(source, http);
            if (created != null && created.enabled()) {
                sources.add(created);
            }
        }
    }

    public static boolean supports(String type) {
        AppConfig.MetricsSourceConfig source = new AppConfig.MetricsSourceConfig();
        source.type = type;
        return create(source, null) != null;
    }

    static MetricsSource create(AppConfig.MetricsSourceConfig source, JsonHttp http) {
        if (source == null || !AppConfig.notBlank(source.type)) {
            return null;
        }
        String type = source.type.trim().toLowerCase(Locale.ROOT);
        return switch (type) {
            case "prometheus", "promql", "thanos", "mimir", "cortex", "victoriametrics", "victoria-metrics" ->
                    new PrometheusMetricsSource(source, http);
            case "influxdb", "influx" -> new InfluxMetricsSource(source, http);
            case "elasticsearch", "opensearch", "elastic" -> new ElasticsearchMetricsSource(source, http);
            default -> null;
        };
    }

    public List<MetricsSource> all() {
        return List.copyOf(sources);
    }

    public Optional<MetricsSource> find(String name) {
        if (name == null || name.isBlank()) {
            return sources.stream().findFirst();
        }
        return sources.stream().filter(source -> source.name().equalsIgnoreCase(name)).findFirst();
    }

    public List<MetricsSource> select(String name) {
        if (name == null || name.isBlank()) {
            return all();
        }
        return find(name).stream().toList();
    }

    public List<SourceStatus> statuses(AppConfig config) {
        List<SourceStatus> statuses = new ArrayList<>();
        if (config.demo) {
            statuses.add(new SourceStatus("demo", "demo", true, "Demo mode: invented checkout-api latency series."));
            return statuses;
        }
        for (AppConfig.MetricsSourceConfig source : config.metricsSources) {
            boolean enabled = find(source.name).isPresent();
            statuses.add(new SourceStatus(source.name, source.type, enabled,
                    enabled ? "Enabled from config" : "Disabled until URL and credentials are configured"));
        }
        return statuses;
    }
}
