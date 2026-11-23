package com.example.shop.modules.ai.agent.automation.dto;

import com.example.shop.modules.ai.agent.entity.AiAutomationExecution;

import java.time.LocalDateTime;
import java.util.UUID;

public record AutomationExecutionDto(
        UUID id,
        UUID ruleId,
        LocalDateTime triggeredAt,
        String status,
        UUID taskId,
        String resultSummary
) {
    public static AutomationExecutionDto from(AiAutomationExecution exec) {
        return new AutomationExecutionDto(
                exec.getId(),
                exec.getRule() != null ? exec.getRule().getId() : null,
                exec.getTriggeredAt(),
                exec.getStatus(),
                exec.getTaskId(),
                exec.getResultSummary()
        );
    }
}
