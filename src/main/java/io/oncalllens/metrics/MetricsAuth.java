package io.oncalllens.metrics;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;

import java.util.LinkedHashMap;
import java.util.Map;

final class MetricsAuth {
    private MetricsAuth() {}

    static Map<String, String> headers(AppConfig.MetricsSourceConfig config) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (AppConfig.notBlank(config.tenant) && AppConfig.notBlank(config.tenantHeader)) {
            headers.put(config.tenantHeader, config.tenant);
        }
        if (AppConfig.notBlank(config.bearerToken)) {
            headers.put("Authorization", "Bearer " + config.bearerToken);
        } else if (AppConfig.notBlank(config.apiKey)) {
            headers.put("Authorization", "ApiKey " + config.apiKey);
        } else if (AppConfig.notBlank(config.token)) {
            headers.put("Authorization", "Token " + config.token);
        } else if (AppConfig.notBlank(config.username) || AppConfig.notBlank(config.password)) {
            headers.put("Authorization", JsonHttp.basic(config.username, config.password));
        }
        return headers;
    }
}
