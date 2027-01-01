package io.oncalllens.http;

import io.oncalllens.security.SecretRedactor;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

public final class JdkHttpTransport implements HttpTransport {
    private final HttpClient client;
    private final SecretRedactor redactor;

    public JdkHttpTransport(SecretRedactor redactor) {
        this.redactor = redactor;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public HttpTransport.HttpResponse send(String method, String url, Map<String, String> headers, String body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(30));
            if (headers != null) {
                headers.forEach(builder::header);
            }
            HttpRequest.BodyPublisher publisher = body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body);
            builder.method(method, publisher);
            java.net.http.HttpResponse<String> response = client.send(builder.build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
            return new HttpTransport.HttpResponse(response.statusCode(), response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConnectorException("HTTP request interrupted: " + redactor.redact(url), e);
        } catch (Exception e) {
            throw new ConnectorException("HTTP request failed: " + redactor.redact(e.getMessage()), e);
        }
    }
}
