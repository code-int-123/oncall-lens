package io.oncalllens.llm;

import java.util.List;

public final class NoneLlmProvider implements LlmProvider {
    @Override public String name() { return "none"; }
    @Override public boolean configured() { return false; }

    @Override
    public LlmReply complete(List<LlmMessage> messages, int maxTokens) {
        throw new IllegalStateException("No LLM provider is configured");
    }
}
