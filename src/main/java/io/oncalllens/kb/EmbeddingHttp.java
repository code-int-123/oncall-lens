package io.oncalllens.kb;

import io.oncalllens.http.ConnectorException;
import io.oncalllens.http.HttpTransport;
import io.oncalllens.json.Jsons;
import io.oncalllens.security.SecretRedactor;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JSON POST helper with retry and exponential backoff for embedding APIs.
 */
public final class EmbeddingHttp {
    private final HttpTransport transport;
    private final SecretRedactor redactor;
    private final int maxRetries;
    private final long backoffMs;

    public EmbeddingHttp(HttpTransport transport, SecretRedactor redactor, int maxRetries, long backoffMs) {
        this.transport = transport;
        this.redactor = redactor == null ? new SecretRedactor() : redactor;
        this.maxRetries = Math.max(1, maxRetries);
        this.backoffMs = Math.max(0, backoffMs);
    }

    public JsonNode post(String url, Map<String, String> headers, Object body) {
        return exchange("POST", url, headers, body == null ? null : Jsons.stringify(body));
    }

    public JsonNode get(String url, Map<String, String> headers) {
        return exchange("GET", url, headers, null);
    }

    private JsonNode exchange(String method, String url, Map<String, String> headers, String body) {
        ConnectorException last = null;
        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                Map<String, String> merged = new LinkedHashMap<>();
                merged.put("Accept", "application/json");
                if (body != null) {
                    merged.put("Content-Type", "application/json");
                }
                if (headers != null) {
                    merged.putAll(headers);
                }
                HttpTransport.HttpResponse response = transport.send(method, url, merged, body);
                if (response.ok()) {
                    return Jsons.parse(response.body() == null || response.body().isBlank() ? "{}" : response.body());
                }
                last = new ConnectorException(redactor.redact(
                        method + " " + url + " failed with HTTP " + response.status() + ": " + truncate(response.body())));
                if (!retryable(response.status()) || attempt == maxRetries) {
                    throw last;
                }
            } catch (ConnectorException e) {
                last = e;
                if (attempt == maxRetries || !retryableMessage(e.getMessage())) {
                    throw e;
                }
            }
            sleep(backoffMs * (1L << (attempt - 1)));
        }
        throw last == null ? new ConnectorException("Embedding request failed") : last;
    }

    static boolean retryable(int status) {
        return status == 429 || status == 500 || status == 502 || status == 503 || status == 504;
    }

    private static boolean retryableMessage(String message) {
        if (message == null) {
            return true;
        }
        return message.contains("HTTP 429") || message.contains("HTTP 500") || message.contains("HTTP 502")
                || message.contains("HTTP 503") || message.contains("HTTP 504")
                || message.contains("HTTP request failed") || message.contains("interrupted");
    }

    private static void sleep(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConnectorException("Embedding retry interrupted", e);
        }
    }

    private static String truncate(String body) {
        if (body == null) {
            return "";
        }
        return body.length() > 400 ? body.substring(0, 400) + "…" : body;
    }
}
