package io.oncalllens.llm;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AzureOpenAiLlmProvider implements LlmProvider {
    private final JsonHttp http;
    private final AppConfig.Llm llm;

    public AzureOpenAiLlmProvider(JsonHttp http, AppConfig.Llm llm) {
        this.http = http;
        this.llm = llm;
    }

    @Override public String name() { return "azure:" + deployment(); }

    @Override
    public boolean configured() {
        return AppConfig.notBlank(llm.azureEndpoint) && AppConfig.notBlank(deployment())
                && AppConfig.notBlank(llm.azureApiKey);
    }

    @Override
    public LlmReply complete(List<LlmMessage> messages, int maxTokens) {
        String endpoint = llm.azureEndpoint.endsWith("/")
                ? llm.azureEndpoint.substring(0, llm.azureEndpoint.length() - 1) : llm.azureEndpoint;
        String url = endpoint + "/openai/deployments/" + deployment()
                + "/chat/completions?api-version=" + llm.azureApiVersion;
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("messages", LlmJson.openAiMessages(messages));
        body.put("max_tokens", Math.max(16, maxTokens));
        body.put("temperature", 0);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("api-key", llm.azureApiKey);
        headers.put("Content-Type", "application/json");
        JsonNode root = http.post(url, headers, body);
        String text = LlmJson.openAiText(root);
        return new LlmReply(text, LlmJson.usage(root, "prompt_tokens", LlmJson.estimate(text)),
                LlmJson.usage(root, "completion_tokens", LlmJson.estimate(text)));
    }

    private String deployment() {
        return AppConfig.notBlank(llm.azureDeployment) ? llm.azureDeployment : llm.model;
    }
}
