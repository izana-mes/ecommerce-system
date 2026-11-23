package com.example.shop.modules.ai.dto;

import com.example.shop.modules.ai.agent.dto.AgentContext;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiChatRequest(
        @NotBlank @Size(max = 2000) String message,
        @Size(max = 80) String productId,
        @Size(max = 80) String conversationId,
        AgentContext context
) {
    public AiChatRequest(String message, String productId, String conversationId) {
        this(message, productId, conversationId, null);
    }
}
