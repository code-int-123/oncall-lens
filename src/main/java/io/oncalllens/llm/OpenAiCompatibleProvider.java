package io.oncalllens.llm;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI chat-completions client. Also used for xAI Grok and any compatible gateway.
 */
public final class OpenAiCompatibleProvider implements LlmProvider {
    private final JsonHttp http;
    private final String name;
    private final String baseUrl;
    private final String apiKey;
    private final String model;

    public OpenAiCompatibleProvider(JsonHttp http, String name, String baseUrl, String apiKey, String model) {
        this.http = http;
        this.name = name;
        this.baseUrl = trim(baseUrl);
        this.apiKey = apiKey == null ? "" : apiKey;
        this.model = model == null || model.isBlank() ? defaultModel(name) : model;
    }

    @Override public String name() { return name + ":" + model; }

    @Override
    public boolean configured() {
        return AppConfig.notBlank(baseUrl) && (AppConfig.notBlank(apiKey) || "ollama".equals(name));
    }

    @Override
    public LlmReply complete(List<LlmMessage> messages, int maxTokens) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", LlmJson.openAiMessages(messages));
        body.put("max_tokens", Math.max(16, maxTokens));
        body.put("temperature", 0);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        headers.put("Content-Type", "application/json");
        if (AppConfig.notBlank(apiKey)) {
            headers.put("Authorization", "Bearer " + apiKey);
        }
        JsonNode root = http.post(baseUrl + "/chat/completions", headers, body);
        String text = LlmJson.openAiText(root);
        return new LlmReply(text, LlmJson.usage(root, "prompt_tokens", LlmJson.estimate(join(messages))),
                LlmJson.usage(root, "completion_tokens", LlmJson.estimate(text)));
    }

    static String defaultModel(String name) {
        if ("grok".equals(name) || "xai".equals(name)) {
            return "grok-4";
        }
        return "gpt-4o-mini";
    }

    private static String trim(String url) {
        if (url == null) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String join(List<LlmMessage> messages) {
        StringBuilder sb = new StringBuilder();
        for (LlmMessage message : messages) {
            sb.append(message.content());
        }
        return sb.toString();
    }
}
