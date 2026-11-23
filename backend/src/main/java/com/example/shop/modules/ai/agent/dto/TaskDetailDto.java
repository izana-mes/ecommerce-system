package com.example.shop.modules.ai.agent.dto;

import java.util.List;
import java.util.UUID;

public record TaskDetailDto(
        UUID id,
        String role,
        String title,
        String goal,
        String status,
        int currentStepIndex,
        String resultSummary,
        List<StepDetailDto> steps,
        List<ApprovalDetailDto> pendingApprovals,
        String createdAt,
        String completedAt
) {
}
