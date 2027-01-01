package io.oncalllens.http;

import io.oncalllens.json.Jsons;
import io.oncalllens.security.SecretRedactor;
import tools.jackson.databind.JsonNode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

public final class JsonHttp {
    private static final int MAX_ATTEMPTS = 3;
    private static final long MAX_RETRY_WAIT_MS = 5_000L;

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

    public HttpTransport.HttpResponse getResponse(String url, Map<String, String> headers) {
        return raw("GET", url, headers, null, true);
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
        HttpTransport.HttpResponse response = sendWithRetry("POST", url, merged, body.toString());
        if (!response.ok()) {
            throw new ConnectorException(redactor.redact(
                    "POST " + url + " failed with HTTP " + response.status() + ": " + truncate(response.body())),
                    response.status());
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
        HttpTransport.HttpResponse response = sendWithRetry(method, url, merged, body);
        if (!response.ok()) {
            throw new ConnectorException(redactor.redact(
                    method + " " + url + " failed with HTTP " + response.status() + ": " + truncate(response.body())),
                    response.status());
        }
        return response;
    }

    private HttpTransport.HttpResponse sendWithRetry(String method, String url, Map<String, String> headers, String body) {
        HttpTransport.HttpResponse last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            last = transport.send(method, url, headers, body);
            if (last.ok() || !retryable(method, last.status()) || attempt == MAX_ATTEMPTS) {
                return last;
            }
            sleep(retryWaitMs(last, attempt));
        }
        return last;
    }

    static boolean retryable(String method, int status) {
        if (status == 429 || status == 503) {
            return true;
        }
        boolean read = method == null || "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
        return read && (status == 502 || status == 504);
    }

    public static long retryWaitMs(HttpTransport.HttpResponse response, int attempt) {
        String retryAfter = response == null ? null : response.header("Retry-After");
        if (retryAfter != null && !retryAfter.isBlank()) {
            String trimmed = retryAfter.trim();
            try {
                long seconds = Long.parseLong(trimmed);
                return Math.min(MAX_RETRY_WAIT_MS, Math.max(0L, seconds * 1000L));
            } catch (NumberFormatException ignored) {
                try {
                    Instant when = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                    long wait = Duration.between(Instant.now(), when).toMillis();
                    return Math.min(MAX_RETRY_WAIT_MS, Math.max(0L, wait));
                } catch (RuntimeException ignoredDate) {
                    // fall through to other vendor headers
                }
            }
        }
        String reset = response == null ? null : response.header("X-RateLimit-Reset");
        if (reset != null && !reset.isBlank()) {
            try {
                long value = Long.parseLong(reset.trim());
                long wait = value > 1_000_000_000L
                        ? value * 1000L - Instant.now().toEpochMilli()
                        : value * 1000L;
                return Math.min(MAX_RETRY_WAIT_MS, Math.max(0L, wait));
            } catch (NumberFormatException ignored) {
                // fall through to exponential backoff
            }
        }
        return Math.min(MAX_RETRY_WAIT_MS, 50L * (1L << (attempt - 1)));
    }

    private static void sleep(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConnectorException("HTTP retry interrupted", e);
        }
    }

    public static String basic(String user, String password) {
        String raw = user + ":" + password;
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static String enc(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    static String truncate(String body) {
        if (body == null) {
            return "";
        }
        String compact = body.replaceAll("\\s+", " ").trim();
        return compact.length() > 180 ? compact.substring(0, 180) + "…" : compact;
    }
}
