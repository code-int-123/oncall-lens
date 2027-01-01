package io.oncalllens.llm;

public record LlmReply(String text, int promptTokens, int completionTokens) {
    public int totalTokens() {
        return Math.max(0, promptTokens) + Math.max(0, completionTokens);
    }
}
