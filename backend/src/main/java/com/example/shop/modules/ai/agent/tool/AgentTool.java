package com.example.shop.modules.ai.agent.tool;

import com.example.shop.modules.user.entity.User;

import java.util.Map;
import java.util.Set;

public interface AgentTool {

    String name();

    String description();

    ToolDomain domain();

    Set<String> allowedRoles();

    ToolRisk risk();

    default boolean requiresApproval() {
        return risk() == ToolRisk.IMPORTANT_MUTATION || risk() == ToolRisk.CRITICAL_FINANCIAL;
    }

    default boolean isAlreadyEffected(Map<String, Object> input, User user) {
        return false;
    }

    Map<String, Object> inputSchema();

    ToolExecutionResult execute(Map<String, Object> input, User user);
}
