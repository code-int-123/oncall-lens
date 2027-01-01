package io.oncalllens.e2e;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

final class HttpJson {
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private HttpJson() {}

    static String get(String url) {
        return send("GET", url, Map.of("Accept", "application/json"), null);
    }

    static String get(String url, Map<String, String> headers) {
        return send("GET", url, headers, null);
    }

    static String post(String url, String body) {
        return send("POST", url, Map.of("Content-Type", "application/json", "Accept", "application/json"), body);
    }

    static String post(String url, Map<String, String> headers, String body) {
        return send("POST", url, headers, body);
    }

    static String put(String url, String body) {
        return send("PUT", url, Map.of("Content-Type", "application/json"), body);
    }

    static int status(String method, String url, Map<String, String> headers, String body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30));
            if (headers != null) {
                headers.forEach(builder::header);
            }
            builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
            return CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString()).statusCode();
        } catch (Exception e) {
            throw new IllegalStateException(method + " " + url + " failed: " + e.getMessage(), e);
        }
    }

    static String send(String method, String url, Map<String, String> headers, String body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30));
            if (headers != null) {
                headers.forEach(builder::header);
            }
            builder.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
            HttpResponse<String> response = CLIENT.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                throw new IllegalStateException(method + " " + url + " -> HTTP " + response.statusCode() + ": " + truncate(response.body()));
            }
            return response.body() == null ? "" : response.body();
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(method + " " + url + " failed: " + e.getMessage(), e);
        }
    }

    static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    static void waitUntil(String label, Duration timeout, Check check) {
        long deadline = System.nanoTime() + timeout.toNanos();
        RuntimeException last = null;
        while (System.nanoTime() < deadline) {
            try {
                if (check.ok()) {
                    return;
                }
            } catch (RuntimeException e) {
                last = e;
            }
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted waiting for " + label, e);
            }
        }
        throw new IllegalStateException("Timed out waiting for " + label + (last == null ? "" : ": " + last.getMessage()), last);
    }

    private static String truncate(String body) {
        if (body == null) {
            return "";
        }
        return body.length() <= 400 ? body : body.substring(0, 400);
    }

    @FunctionalInterface
    interface Check {
        boolean ok();
    }
}
