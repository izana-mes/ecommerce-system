package com.example.shop.modules.ai.agent.planner;

import java.util.List;

public record PlanDraft(
        String title,
        String goal,
        String reasoning,
        List<StepDraft> steps
) {
}
