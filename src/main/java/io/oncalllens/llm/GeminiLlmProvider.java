package io.oncalllens.llm;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class GeminiLlmProvider implements LlmProvider {
    private final JsonHttp http;
    private final AppConfig.Llm llm;
    private final boolean vertex;

    public GeminiLlmProvider(JsonHttp http, AppConfig.Llm llm, boolean vertex) {
        this.http = http;
        this.llm = llm;
        this.vertex = vertex;
    }

    @Override public String name() { return (vertex ? "vertex:" : "gemini:") + model(); }

    @Override
    public boolean configured() {
        if (vertex) {
            return AppConfig.notBlank(llm.vertexProject) && AppConfig.notBlank(llm.vertexAccessToken);
        }
        return AppConfig.notBlank(llm.geminiApiKey) || AppConfig.notBlank(llm.apiKey);
    }

    @Override
    public LlmReply complete(List<LlmMessage> messages, int maxTokens) {
        String url = url();
        List<Map<String, Object>> contents = new ArrayList<>();
        String system = "";
        for (LlmMessage message : messages) {
            if ("system".equals(message.role())) {
                system = message.content();
                continue;
            }
            contents.add(Map.of(
                    "role", "assistant".equals(message.role()) ? "model" : "user",
                    "parts", List.of(Map.of("text", message.content()))
            ));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("contents", contents);
        if (!system.isBlank()) {
            body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", system))));
        }
        body.put("generationConfig", Map.of("maxOutputTokens", Math.max(16, maxTokens), "temperature", 0));
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        if (vertex) {
            headers.put("Authorization", "Bearer " + llm.vertexAccessToken);
        }
        JsonNode root = http.post(url, headers, body);
        String text = "";
        JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
        if (parts.isArray() && parts.size() > 0) {
            text = Jsons.text(parts.get(0), "text");
        }
        int in = root.path("usageMetadata").path("promptTokenCount").asInt(LlmJson.estimate(system));
        int out = root.path("usageMetadata").path("candidatesTokenCount").asInt(LlmJson.estimate(text));
        return new LlmReply(text, in, out);
    }

    private String url() {
        if (vertex) {
            String base = AppConfig.notBlank(llm.baseUrl) ? llm.baseUrl.replaceAll("/$", "")
                    : "https://" + llm.vertexLocation + "-aiplatform.googleapis.com";
            return base + "/v1/projects/" + llm.vertexProject + "/locations/" + llm.vertexLocation
                    + "/publishers/google/models/" + model() + ":generateContent";
        }
        String base = AppConfig.notBlank(llm.baseUrl) ? llm.baseUrl.replaceAll("/$", "")
                : "https://generativelanguage.googleapis.com";
        String key = AppConfig.notBlank(llm.geminiApiKey) ? llm.geminiApiKey : llm.apiKey;
        return base + "/v1beta/models/" + model() + ":generateContent?key=" + key;
    }

    private String model() {
        if (AppConfig.notBlank(llm.model)) {
            return llm.model;
        }
        return vertex ? "gemini-2.0-flash" : "gemini-2.0-flash";
    }
}
