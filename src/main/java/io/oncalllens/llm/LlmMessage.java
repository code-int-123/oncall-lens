package io.oncalllens.llm;

public record LlmMessage(String role, String content) {
    public static LlmMessage system(String content) {
        return new LlmMessage("system", content == null ? "" : content);
    }

    public static LlmMessage user(String content) {
        return new LlmMessage("user", content == null ? "" : content);
    }

    public static LlmMessage assistant(String content) {
        return new LlmMessage("assistant", content == null ? "" : content);
    }
}
