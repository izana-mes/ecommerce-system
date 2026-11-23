package com.example.shop.modules.ai.agent.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateTaskRequest(
        @NotBlank(message = "Goal is required")
        @Size(max = 2000, message = "Goal must be under 2000 characters")
        String goal,
        AgentContext context
) {
    public CreateTaskRequest(String goal) {
        this(goal, null);
    }
}
