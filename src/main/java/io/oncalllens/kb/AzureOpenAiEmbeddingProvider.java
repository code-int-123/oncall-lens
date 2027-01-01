package io.oncalllens.kb;

import io.oncalllens.config.AppConfig;

import java.util.LinkedHashMap;
import java.util.Map;

public final class AzureOpenAiEmbeddingProvider extends OpenAiEmbeddingProvider {
    public AzureOpenAiEmbeddingProvider(EmbeddingHttp http, AppConfig.Kb kb) {
        super(http, url(kb), headers(kb), kb.azureOpenai.deployment, "azure-openai",
                kb.embeddingBatchSize, Map.of(), 1536);
    }

    static String url(AppConfig.Kb kb) {
        String endpoint = OpenAiEmbeddingProvider.trimSlash(kb.azureOpenai.endpoint);
        String deployment = kb.azureOpenai.deployment;
        String version = AppConfig.notBlank(kb.azureOpenai.apiVersion) ? kb.azureOpenai.apiVersion : "2024-10-21";
        return endpoint + "/openai/deployments/" + deployment + "/embeddings?api-version=" + version;
    }

    static Map<String, String> headers(AppConfig.Kb kb) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (AppConfig.notBlank(kb.azureOpenai.entraToken)) {
            headers.put("Authorization", "Bearer " + kb.azureOpenai.entraToken);
        } else {
            headers.put("api-key", kb.azureOpenai.apiKey == null ? "" : kb.azureOpenai.apiKey);
        }
        return headers;
    }
}
