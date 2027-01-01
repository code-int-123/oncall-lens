package io.oncalllens.llm;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import io.oncalllens.json.Jsons;
import io.oncalllens.kb.AwsSigV4;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BedrockConverseProvider implements LlmProvider {
    private final JsonHttp http;
    private final AppConfig.Llm llm;

    public BedrockConverseProvider(JsonHttp http, AppConfig.Llm llm) {
        this.http = http;
        this.llm = llm;
    }

    @Override public String name() { return "bedrock:" + model(); }

    @Override
    public boolean configured() {
        return AppConfig.notBlank(llm.bedrockAccessKey) && AppConfig.notBlank(llm.bedrockSecretKey)
                && AppConfig.notBlank(model());
    }

    @Override
    public LlmReply complete(List<LlmMessage> messages, int maxTokens) {
        String region = AppConfig.notBlank(llm.bedrockRegion) ? llm.bedrockRegion : "us-east-1";
        String url = AppConfig.notBlank(llm.bedrockEndpoint)
                ? llm.bedrockEndpoint.replaceAll("/$", "") + "/model/" + model() + "/converse"
                : "https://bedrock-runtime." + region + ".amazonaws.com/model/" + model() + "/converse";
        Map<String, Object> body = new LinkedHashMap<>();
        List<Map<String, Object>> converse = new ArrayList<>();
        String system = "";
        for (LlmMessage message : messages) {
            if ("system".equals(message.role())) {
                system = message.content();
                continue;
            }
            converse.add(Map.of(
                    "role", "assistant".equals(message.role()) ? "assistant" : "user",
                    "content", List.of(Map.of("text", message.content()))
            ));
        }
        body.put("messages", converse);
        if (!system.isBlank()) {
            body.put("system", List.of(Map.of("text", system)));
        }
        body.put("inferenceConfig", Map.of("maxTokens", Math.max(16, maxTokens), "temperature", 0));
        String payload = Jsons.stringify(body);
        Map<String, String> headers = AwsSigV4.sign("POST", URI.create(url),
                Map.of("content-type", "application/json", "accept", "application/json"),
                payload, llm.bedrockAccessKey, llm.bedrockSecretKey, llm.bedrockSessionToken,
                region, "bedrock", Instant.now());
        JsonNode root = http.post(url, headers, body);
        String text = "";
        JsonNode content = root.path("output").path("message").path("content");
        if (content.isArray() && content.size() > 0) {
            text = Jsons.text(content.get(0), "text");
        }
        int in = root.path("usage").path("inputTokens").asInt(LlmJson.estimate(payload));
        int out = root.path("usage").path("outputTokens").asInt(LlmJson.estimate(text));
        return new LlmReply(text, in, out);
    }

    private String model() {
        return AppConfig.notBlank(llm.model) ? llm.model : "anthropic.claude-3-haiku-20240307-v1:0";
    }
}
