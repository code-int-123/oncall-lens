package io.oncalllens.llm;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class OllamaLlmProvider implements LlmProvider {
    private final JsonHttp http;
    private final AppConfig.Llm llm;

    public OllamaLlmProvider(JsonHttp http, AppConfig.Llm llm) {
        this.http = http;
        this.llm = llm;
    }

    @Override public String name() { return "ollama:" + model(); }

    @Override
    public boolean configured() {
        return AppConfig.notBlank(llm.ollamaUrl) || AppConfig.notBlank(llm.baseUrl);
    }

    @Override
    public LlmReply complete(List<LlmMessage> messages, int maxTokens) {
        String base = AppConfig.notBlank(llm.baseUrl) ? llm.baseUrl : llm.ollamaUrl;
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model());
        body.put("messages", LlmJson.openAiMessages(messages));
        body.put("stream", false);
        body.put("options", Map.of("num_predict", Math.max(16, maxTokens)));
        JsonNode root = http.post(base + "/api/chat", Map.of("Content-Type", "application/json"), body);
        String text = Jsons.text(root.path("message"), "content");
        int in = root.path("prompt_eval_count").asInt(LlmJson.estimate(text));
        int out = root.path("eval_count").asInt(LlmJson.estimate(text));
        return new LlmReply(text, in, out);
    }

    private String model() {
        return AppConfig.notBlank(llm.model) ? llm.model : "llama3.2";
    }
}
