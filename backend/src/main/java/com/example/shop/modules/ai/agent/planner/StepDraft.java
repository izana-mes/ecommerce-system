package com.example.shop.modules.ai.agent.planner;

import java.util.Map;

public record StepDraft(
        int stepIndex,
        String description,
        String toolName,
        Map<String, Object> toolArguments,
        boolean requiresApproval,
        String actionSummary
) {
}
