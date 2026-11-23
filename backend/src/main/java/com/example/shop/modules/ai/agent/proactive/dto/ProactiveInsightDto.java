package com.example.shop.modules.ai.agent.proactive.dto;

import java.util.UUID;

public record ProactiveInsightDto(
        UUID id,
        String targetRole,
        String category,
        String title,
        String summary,
        String evidence,
        String suggestedAction,
        String suggestedGoal,
        String priority,
        String status,
        String createdAt,
        String explanation
) {
    public ProactiveInsightDto(
            UUID id,
            String targetRole,
            String category,
            String title,
            String summary,
            String evidence,
            String suggestedAction,
            String suggestedGoal,
            String priority,
            String status,
            String createdAt
    ) {
        this(id, targetRole, category, title, summary, evidence, suggestedAction, suggestedGoal, priority, status, createdAt, null);
    }
}
