package com.example.shop.modules.ai.agent.dto;

public record DecideApprovalRequest(
        boolean approved,
        String note
) {
}
