package io.oncalllens.http;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class FixtureTransport implements HttpTransport {
    private final List<Rule> rules = new ArrayList<>();
    private String lastMethod;
    private String lastUrl;
    private String lastBody;
    private Map<String, String> lastHeaders = Map.of();

    public FixtureTransport on(String method, String urlContains, String classpathResource) {
        rules.add(new Rule(method, urlContains, read(classpathResource), 200));
        return this;
    }

    public FixtureTransport onStatus(String method, String urlContains, int status, String body) {
        rules.add(new Rule(method, urlContains, body, status));
        return this;
    }

    public FixtureTransport onBody(String method, String urlContains, String body) {
        rules.add(new Rule(method, urlContains, body, 200));
        return this;
    }

    @Override
    public HttpResponse send(String method, String url, Map<String, String> headers, String body) {
        this.lastMethod = method;
        this.lastUrl = url;
        this.lastBody = body;
        this.lastHeaders = headers == null ? Map.of() : Map.copyOf(headers);
        for (Rule rule : rules) {
            if (rule.method.equalsIgnoreCase(method) && url.contains(rule.urlContains)) {
                return new HttpResponse(rule.status, rule.body);
            }
        }
        return new HttpResponse(404, "{\"error\":\"no fixture for " + method + " " + url + "\"}");
    }

    public String lastMethod() {
        return lastMethod;
    }

    public String lastUrl() {
        return lastUrl;
    }

    public String lastBody() {
        return lastBody;
    }

    public Map<String, String> lastHeaders() {
        return lastHeaders;
    }

    private static String read(String resource) {
        try (InputStream in = FixtureTransport.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalArgumentException("Missing fixture " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Rule(String method, String urlContains, String body, int status) {}
}
