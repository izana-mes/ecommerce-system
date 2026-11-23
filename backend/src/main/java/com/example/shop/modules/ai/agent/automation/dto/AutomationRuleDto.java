package com.example.shop.modules.ai.agent.automation.dto;

import com.example.shop.modules.ai.agent.entity.AiAutomationRule;
import com.example.shop.modules.ai.agent.entity.AutomationTriggerType;

import java.time.LocalDateTime;
import java.util.UUID;

public record AutomationRuleDto(
        UUID id,
        String name,
        String description,
        AutomationTriggerType triggerType,
        String actionGoal,
        boolean isEnabled,
        LocalDateTime lastRunAt,
        long runCount,
        LocalDateTime createdAt
) {
    public static AutomationRuleDto from(AiAutomationRule rule) {
        return new AutomationRuleDto(
                rule.getId(),
                rule.getName(),
                rule.getDescription(),
                rule.getTriggerType(),
                rule.getActionGoal(),
                rule.isEnabled(),
                rule.getLastRunAt(),
                rule.getRunCount(),
                rule.getCreatedAt()
        );
    }
}
