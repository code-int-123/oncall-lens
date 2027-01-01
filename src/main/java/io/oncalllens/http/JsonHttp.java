package io.oncalllens.http;

import io.oncalllens.json.Jsons;
import io.oncalllens.security.SecretRedactor;
import tools.jackson.databind.JsonNode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

public final class JsonHttp {
    private final HttpTransport transport;
    private final SecretRedactor redactor;

    public JsonHttp(HttpTransport transport, SecretRedactor redactor) {
        this.transport = transport;
        this.redactor = redactor;
    }

    public HttpTransport transport() {
        return transport;
    }

    public SecretRedactor redactor() {
        return redactor;
    }

    public JsonNode get(String url, Map<String, String> headers) {
        return exchange("GET", url, headers, null);
    }

    public JsonNode post(String url, Map<String, String> headers, Object body) {
        return exchange("POST", url, headers, body == null ? null : Jsons.stringify(body));
    }

    public JsonNode postForm(String url, Map<String, String> headers, Map<String, String> form) {
        StringBuilder body = new StringBuilder();
        if (form != null) {
            form.forEach((key, value) -> {
                if (!body.isEmpty()) {
                    body.append('&');
                }
                body.append(enc(key)).append('=').append(enc(value == null ? "" : value));
            });
        }
        Map<String, String> merged = new LinkedHashMap<>();
        merged.put("Content-Type", "application/x-www-form-urlencoded");
        merged.put("Accept", "application/json");
        if (headers != null) {
            merged.putAll(headers);
        }
        HttpTransport.HttpResponse response = transport.send("POST", url, merged, body.toString());
        if (!response.ok()) {
            throw new ConnectorException(redactor.redact(
                    "POST " + url + " failed with HTTP " + response.status() + ": " + truncate(response.body())));
        }
        if (response.body() == null || response.body().isBlank()) {
            return Jsons.parse("{}");
        }
        return Jsons.parse(response.body());
    }

    public JsonNode put(String url, Map<String, String> headers, Object body) {
        return exchange("PUT", url, headers, body == null ? null : Jsons.stringify(body));
    }

    public JsonNode patch(String url, Map<String, String> headers, Object body) {
        return exchange("PATCH", url, headers, body == null ? null : Jsons.stringify(body));
    }

    public JsonNode exchange(String method, String url, Map<String, String> headers, String body) {
        HttpTransport.HttpResponse response = raw(method, url, headers, body, true);
        if (response.body() == null || response.body().isBlank()) {
            return Jsons.parse("{}");
        }
        try {
            return Jsons.parse(response.body());
        } catch (Exception e) {
            throw new ConnectorException("Failed to parse JSON from " + redactor.redact(url), e);
        }
    }

    public String raw(String method, String url, Map<String, String> headers, String body) {
        return raw(method, url, headers, body, false).body();
    }

    private HttpTransport.HttpResponse raw(String method, String url, Map<String, String> headers, String body,
                                           boolean jsonDefault) {
        Map<String, String> merged = new LinkedHashMap<>();
        if (jsonDefault) {
            merged.put("Accept", "application/json");
            if (body != null) {
                merged.put("Content-Type", "application/json");
            }
        }
        if (headers != null) {
            merged.putAll(headers);
        }
        HttpTransport.HttpResponse response = transport.send(method, url, merged, body);
        if (!response.ok()) {
            throw new ConnectorException(redactor.redact(
                    method + " " + url + " failed with HTTP " + response.status() + ": " + truncate(response.body())));
        }
        return response;
    }

    public static String basic(String user, String password) {
        String raw = user + ":" + password;
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String truncate(String body) {
        if (body == null) {
            return "";
        }
        return body.length() > 400 ? body.substring(0, 400) + "…" : body;
    }
}
