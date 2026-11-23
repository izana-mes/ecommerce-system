package com.example.shop.modules.ai.agent.orchestrator;

import lombok.Getter;

@Getter
public class AgentExecutionBudget {
    private final int maxIterations;
    private final int maxToolCalls;
    private final long maxExecutionDurationMillis;

    public AgentExecutionBudget() {
        this(5, 10, 60_000L);
    }

    public AgentExecutionBudget(int maxIterations, int maxToolCalls, long maxExecutionDurationMillis) {
        this.maxIterations = maxIterations;
        this.maxToolCalls = maxToolCalls;
        this.maxExecutionDurationMillis = maxExecutionDurationMillis;
    }
}
