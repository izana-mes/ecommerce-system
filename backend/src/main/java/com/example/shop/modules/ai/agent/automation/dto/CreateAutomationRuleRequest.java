package com.example.shop.modules.ai.agent.automation.dto;

import com.example.shop.modules.ai.agent.entity.AutomationTriggerType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateAutomationRuleRequest(
        @NotBlank @Size(max = 200) String name,
        String description,
        @NotNull AutomationTriggerType triggerType,
        String triggerConfig,
        @NotBlank @Size(max = 1000) String actionGoal
) {
}
