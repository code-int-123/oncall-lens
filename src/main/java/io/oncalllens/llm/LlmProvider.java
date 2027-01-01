package io.oncalllens.llm;

import java.util.List;

public interface LlmProvider {
    String name();

    boolean configured();

    LlmReply complete(List<LlmMessage> messages, int maxTokens);
}
