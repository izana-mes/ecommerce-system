package com.example.shop.modules.ai.agent.dto;

import java.util.Map;

public record AgentContext(
        String currentPage,
        String entityType,
        String entityId,
        String entityName,
        Map<String, String> extra
) {
}
