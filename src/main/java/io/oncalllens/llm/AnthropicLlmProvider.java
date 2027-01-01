package io.oncalllens.llm;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AnthropicLlmProvider implements LlmProvider {
    private final JsonHttp http;
    private final AppConfig.Llm llm;

    public AnthropicLlmProvider(JsonHttp http, AppConfig.Llm llm) {
        this.http = http;
        this.llm = llm;
    }

    @Override public String name() { return "anthropic:" + model(); }

    @Override
    public boolean configured() {
        return AppConfig.notBlank(llm.apiKey);
    }

    @Override
    public LlmReply complete(List<LlmMessage> messages, int maxTokens) {
        String base = AppConfig.notBlank(llm.baseUrl) ? llm.baseUrl.replaceAll("/$", "") : "https://api.anthropic.com";
        String system = "";
        List<Map<String, Object>> chat = new ArrayList<>();
        for (LlmMessage message : messages) {
            if ("system".equals(message.role())) {
                system = message.content();
            } else {
                chat.add(Map.of("role", "assistant".equals(message.role()) ? "assistant" : "user",
                        "content", message.content()));
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model());
        body.put("max_tokens", Math.max(16, maxTokens));
        body.put("messages", chat);
        if (!system.isBlank()) {
            body.put("system", system);
        }
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("x-api-key", llm.apiKey);
        headers.put("anthropic-version", llm.anthropicVersion);
        headers.put("Content-Type", "application/json");
        JsonNode root = http.post(base + "/v1/messages", headers, body);
        String text = "";
        JsonNode content = root.path("content");
        if (content.isArray() && content.size() > 0) {
            text = Jsons.text(content.get(0), "text");
        }
        int in = root.path("usage").path("input_tokens").asInt(LlmJson.estimate(system));
        int out = root.path("usage").path("output_tokens").asInt(LlmJson.estimate(text));
        return new LlmReply(text, in, out);
    }

    private String model() {
        return AppConfig.notBlank(llm.model) ? llm.model : "claude-3-5-haiku-latest";
    }
}
