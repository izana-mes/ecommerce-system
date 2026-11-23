package com.example.shop.modules.ai.agent.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record ApprovalDetailDto(
        UUID id,
        UUID taskId,
        UUID stepId,
        String actionType,
        String actionSummary,
        String impactLevel,
        String status,
        String token,
        LocalDateTime expiresAt
) {
}
