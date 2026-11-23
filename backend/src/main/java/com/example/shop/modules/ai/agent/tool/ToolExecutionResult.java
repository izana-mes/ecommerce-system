package com.example.shop.modules.ai.agent.tool;

import com.example.shop.modules.ai.dto.AiProductDto;

import java.util.List;
import java.util.Map;

public record ToolExecutionResult(
        boolean success,
        String message,
        Object data,
        List<AiProductDto> products,
        Map<String, Object> metrics,
        boolean requiresApproval,
        String actionSummary
) {
    public static ToolExecutionResult readSuccess(Object data) {
        return new ToolExecutionResult(true, "Read successful", data, List.of(), Map.of(), false, null);
    }

    public static ToolExecutionResult readSuccess(Object data, List<AiProductDto> products) {
        return new ToolExecutionResult(true, "Read successful", data, products != null ? products : List.of(), Map.of(), false, null);
    }

    public static ToolExecutionResult mutationSuccess(String message, Object data) {
        return new ToolExecutionResult(true, message, data, List.of(), Map.of(), false, null);
    }

    public static ToolExecutionResult failure(String message) {
        return new ToolExecutionResult(false, message, null, List.of(), Map.of(), false, null);
    }

    public static ToolExecutionResult requiresConfirmation(String actionSummary, Object previewData) {
        return new ToolExecutionResult(false, "Action requires explicit user confirmation", previewData, List.of(), Map.of(), true, actionSummary);
    }
}
