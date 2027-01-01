package io.oncalllens.llm;

import io.oncalllens.config.AppConfig;
import io.oncalllens.http.JsonHttp;

public final class LlmProviders {
    private LlmProviders() {}

    public static LlmProvider create(AppConfig config, JsonHttp http) {
        if (config == null || config.llm == null || !config.llm.configured() || http == null) {
            return new NoneLlmProvider();
        }
        String provider = config.llm.provider.trim().toLowerCase();
        return switch (provider) {
            case "openai", "openai-compatible" -> new OpenAiCompatibleProvider(http, "openai",
                    blank(config.llm.baseUrl, "https://api.openai.com/v1"), config.llm.apiKey, config.llm.model);
            case "grok", "xai" -> new OpenAiCompatibleProvider(http, "grok",
                    blank(config.llm.baseUrl, "https://api.x.ai/v1"), config.llm.apiKey, config.llm.model);
            case "azure", "azure-openai" -> new AzureOpenAiLlmProvider(http, config.llm);
            case "bedrock" -> new BedrockConverseProvider(http, config.llm);
            case "anthropic" -> new AnthropicLlmProvider(http, config.llm);
            case "gemini" -> new GeminiLlmProvider(http, config.llm, false);
            case "vertex" -> new GeminiLlmProvider(http, config.llm, true);
            case "ollama" -> new OllamaLlmProvider(http, config.llm);
            default -> new NoneLlmProvider();
        };
    }

    private static String blank(String value, String fallback) {
        return AppConfig.notBlank(value) ? value : fallback;
    }
}
