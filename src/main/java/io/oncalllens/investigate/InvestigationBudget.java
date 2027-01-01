package io.oncalllens.investigate;

public final class InvestigationBudget {
    private final int maxToolCalls;
    private final int maxTokens;
    private final long deadlineMs;
    private int toolCalls;
    private int tokens;

    public InvestigationBudget(int maxToolCalls, int maxTokens, int maxMillis) {
        this.maxToolCalls = Math.max(1, maxToolCalls);
        this.maxTokens = Math.max(16, maxTokens);
        this.deadlineMs = System.currentTimeMillis() + Math.max(100, maxMillis);
    }

    public boolean exhausted() {
        return toolCalls >= maxToolCalls || tokens >= maxTokens || System.currentTimeMillis() >= deadlineMs;
    }

    public void addToolCall() {
        toolCalls++;
    }

    public void addTokens(int count) {
        tokens += Math.max(0, count);
    }

    public int toolCalls() { return toolCalls; }
    public int tokens() { return tokens; }
    public int maxToolCalls() { return maxToolCalls; }
    public int maxTokens() { return maxTokens; }
}
