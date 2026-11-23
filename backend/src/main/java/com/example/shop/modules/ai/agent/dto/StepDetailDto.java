package com.example.shop.modules.ai.agent.dto;

import java.util.UUID;

public record StepDetailDto(
        UUID id,
        int stepIndex,
        String description,
        String toolName,
        String status,
        boolean requiresApproval,
        String approvalStatus,
        String outputData,
        String errorMessage
) {
}
