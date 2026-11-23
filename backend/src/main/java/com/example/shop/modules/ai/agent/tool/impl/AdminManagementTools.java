package com.example.shop.modules.ai.agent.tool.impl;

import com.example.shop.modules.admin.service.AdminDashboardService;
import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.ToolDomain;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.ToolRisk;
import com.example.shop.modules.product.service.ProductService;
import com.example.shop.modules.productapproval.entity.ProductChangeRequestStatus;
import com.example.shop.modules.productapproval.repository.ProductChangeRequestRepository;
import com.example.shop.modules.productapproval.service.ProductChangeRequestService;
import com.example.shop.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class AdminManagementTools {

    private final AdminDashboardService adminDashboard;
    private final ProductChangeRequestRepository changeRequestRepo;
    private final ProductChangeRequestService changeRequestService;
    private final ProductService productService;

    public List<AgentTool> createTools() {
        return List.of(
                new GetPlatformMetricsTool(),
                new GetModerationQueueTool(),
                new ReviewProductModerationTool(),
                new GetLowStockAlertsTool()
        );
    }

    private class GetPlatformMetricsTool implements AgentTool {
        @Override public String name() { return "get_platform_metrics"; }
        @Override public String description() { return "View live platform metrics: revenue, order volumes, user counts, and active listings."; }
        @Override public ToolDomain domain() { return ToolDomain.ADMIN; }
        @Override public Set<String> allowedRoles() { return Set.of("ADMIN"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAdmin(user);
            return ToolExecutionResult.readSuccess(adminDashboard.getDashboard(30, 10, 5));
        }
    }

    private class GetModerationQueueTool implements AgentTool {
        @Override public String name() { return "get_moderation_queue"; }
        @Override public String description() { return "List pending product changes and new product listings awaiting admin approval."; }
        @Override public ToolDomain domain() { return ToolDomain.ADMIN; }
        @Override public Set<String> allowedRoles() { return Set.of("ADMIN"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAdmin(user);
            var page = changeRequestRepo.findByStatusOrderByCreatedAtAsc(ProductChangeRequestStatus.PENDING, PageRequest.of(0, 20));
            var list = page.getContent().stream().map(r -> Map.of(
                    "requestId", r.getId(),
                    "actionType", r.getActionType(),
                    "targetProductId", r.getTargetProductId() != null ? r.getTargetProductId() : "NEW",
                    "submittedBy", r.getRequestedBy() != null ? r.getRequestedBy().getEmail() : "unknown",
                    "createdAt", r.getCreatedAt()
            )).toList();
            return ToolExecutionResult.readSuccess(Map.of("pendingCount", page.getTotalElements(), "items", list));
        }
    }

    private class ReviewProductModerationTool implements AgentTool {
        @Override public String name() { return "review_product_moderation"; }
        @Override public String description() { return "Approve or reject a pending product change request."; }
        @Override public ToolDomain domain() { return ToolDomain.ADMIN; }
        @Override public Set<String> allowedRoles() { return Set.of("ADMIN"); }
        @Override public ToolRisk risk() { return ToolRisk.IMPORTANT_MUTATION; }
        @Override public boolean requiresApproval() { return true; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("requestId", "decision"), "properties", Map.of(
                    "requestId", Map.of("type", "string", "description", "UUID of the pending change request"),
                    "decision", Map.of("type", "string", "description", "APPROVE or REJECT"),
                    "note", Map.of("type", "string", "description", "Reviewer notes")
            ));
        }
        @Override
        public boolean isAlreadyEffected(Map<String, Object> input, User user) {
            Object rawId = input != null ? input.get("requestId") : null;
            if (rawId == null) return false;
            try {
                UUID reqId = UUID.fromString(String.valueOf(rawId));
                var pending = changeRequestService.listRequests("PENDING");
                return pending != null && pending.stream().noneMatch(r -> r.getId().equals(reqId));
            } catch (Exception e) {
                return false;
            }
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAdmin(user);
            UUID reqId = UUID.fromString(String.valueOf(input.get("requestId")));
            String decision = String.valueOf(input.get("decision")).toUpperCase();
            String note = input.get("note") != null ? String.valueOf(input.get("note")) : "Reviewed via AI Agent";

            try {
                if ("APPROVE".equals(decision)) {
                    var res = changeRequestService.approve(reqId, user, note);
                    return ToolExecutionResult.mutationSuccess("Product change request approved.", res);
                } else if ("REJECT".equals(decision)) {
                    var res = changeRequestService.reject(reqId, user, note);
                    return ToolExecutionResult.mutationSuccess("Product change request rejected.", res);
                } else {
                    return ToolExecutionResult.failure("Invalid decision: " + decision + ". Must be APPROVE or REJECT.");
                }
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to review request: " + e.getMessage());
            }
        }
    }

    private class GetLowStockAlertsTool implements AgentTool {
        @Override public String name() { return "get_low_stock_alerts"; }
        @Override public String description() { return "Get catalog items whose inventory has fallen below safety thresholds."; }
        @Override public ToolDomain domain() { return ToolDomain.ADMIN; }
        @Override public Set<String> allowedRoles() { return Set.of("ADMIN"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAdmin(user);
            var health = productService.getInventoryHealth(5);
            return ToolExecutionResult.readSuccess(health);
        }
    }

    private static void requireAdmin(User user) {
        if (user == null) throw new AccessDeniedException("Admin authentication required.");
        boolean isAdmin = user.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        if (!isAdmin) throw new AccessDeniedException("Only platform administrators may access this tool.");
    }
}
