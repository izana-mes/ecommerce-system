package com.example.shop.modules.ai.agent.tool.impl;

import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.ToolDomain;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.ToolRisk;
import com.example.shop.modules.shipper.dto.ShipperDtos;
import com.example.shop.modules.shipper.service.ShipperRealtimeService;
import com.example.shop.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class ShipperManagementTools {

    private final ShipperRealtimeService shipperService;

    public List<AgentTool> createTools() {
        return List.of(
                new GetAssignedDeliveriesTool(),
                new GetDeliveryPerformanceTool(),
                new ReportDeliveryIssueTool(),
                new ListAvailableOrdersTool(),
                new ClaimDeliveryOrderTool(),
                new UpdateDeliveryStatusTool()
        );
    }

    private class GetAssignedDeliveriesTool implements AgentTool {
        @Override public String name() { return "get_assigned_deliveries"; }
        @Override public String description() { return "View all delivery orders currently assigned to the authenticated shipper."; }
        @Override public ToolDomain domain() { return ToolDomain.SHIPPER; }
        @Override public Set<String> allowedRoles() { return Set.of("SHIPPER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            var orders = shipperService.listMyAssignedOrders(user, false, 50);
            return ToolExecutionResult.readSuccess(orders);
        }
    }

    private class GetDeliveryPerformanceTool implements AgentTool {
        @Override public String name() { return "get_delivery_performance"; }
        @Override public String description() { return "Get fulfillment stats, on-time delivery rates, and completed drop-offs."; }
        @Override public ToolDomain domain() { return ToolDomain.SHIPPER; }
        @Override public Set<String> allowedRoles() { return Set.of("SHIPPER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID shipperId = requireAuth(user);
            return ToolExecutionResult.readSuccess(shipperService.getPerformance(shipperId, null, null));
        }
    }

    private class ReportDeliveryIssueTool implements AgentTool {        @Override public String name() { return "report_delivery_issue"; }
        @Override public String description() { return "Log an operational issue encountered during delivery for an assigned order."; }
        @Override public ToolDomain domain() { return ToolDomain.SHIPPER; }
        @Override public Set<String> allowedRoles() { return Set.of("SHIPPER"); }
        @Override public ToolRisk risk() { return ToolRisk.IMPORTANT_MUTATION; }
        @Override public boolean requiresApproval() { return true; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("orderId", "issueType", "description"), "properties", Map.of(
                    "orderId", Map.of("type", "integer", "description", "Order numeric ID"),
                    "issueType", Map.of("type", "string", "description", "CUSTOMER_UNREACHABLE, WRONG_ADDRESS, PACKAGE_DAMAGED, or WEATHER_DELAY"),
                    "description", Map.of("type", "string", "description", "Details of the issue")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            long orderId = input.get("orderId") instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(input.get("orderId")));
            String type = String.valueOf(input.get("issueType"));
            String desc = String.valueOf(input.get("description"));

            ShipperDtos.IssueCreateRequest req = new ShipperDtos.IssueCreateRequest();
            req.setIssueType(type);
            req.setMessage(desc);

            try {
                var issue = shipperService.createIssue(user, orderId, req);
                return ToolExecutionResult.mutationSuccess("Delivery issue logged successfully.", issue);
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to report issue: " + e.getMessage());
            }
        }
    }

    private class ListAvailableOrdersTool implements AgentTool {
        @Override public String name() { return "list_available_orders"; }
        @Override public String description() { return "List unassigned delivery orders available for a shipper to claim."; }
        @Override public ToolDomain domain() { return ToolDomain.SHIPPER; }
        @Override public Set<String> allowedRoles() { return Set.of("SHIPPER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            int limit = 20;
            if (input != null && input.get("limit") instanceof Number n) {
                limit = n.intValue();
            }
            var orders = shipperService.listAvailableOrders(user, limit);
            return ToolExecutionResult.readSuccess(orders);
        }
    }

    private class ClaimDeliveryOrderTool implements AgentTool {
        @Override public String name() { return "claim_delivery_order"; }
        @Override public String description() { return "Claim an available order to begin delivery."; }
        @Override public ToolDomain domain() { return ToolDomain.SHIPPER; }
        @Override public Set<String> allowedRoles() { return Set.of("SHIPPER"); }
        @Override public ToolRisk risk() { return ToolRisk.IMPORTANT_MUTATION; }
        @Override public boolean requiresApproval() { return true; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("orderId"), "properties", Map.of(
                    "orderId", Map.of("type", "integer", "description", "Order numeric ID to claim")
            ));
        }
        @Override
        public boolean isAlreadyEffected(Map<String, Object> input, User user) {
            if (user == null) return false;
            Object rawId = input != null ? input.get("orderId") : null;
            if (rawId == null) return false;
            try {
                long orderId = rawId instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(rawId));
                var assigned = shipperService.listMyAssignedOrders(user, false, 50);
                return assigned != null && assigned.stream().anyMatch(o -> o.getOrderId() != null && o.getOrderId().equals(orderId));
            } catch (Exception e) {
                return false;
            }
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            long orderId = input.get("orderId") instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(input.get("orderId")));
            try {
                var tracking = shipperService.claimOrder(user, orderId);
                return ToolExecutionResult.mutationSuccess("Order claimed successfully.", tracking);
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to claim order: " + e.getMessage());
            }
        }
    }

    private class UpdateDeliveryStatusTool implements AgentTool {
        @Override public String name() { return "update_delivery_status"; }
        @Override public String description() { return "Update the delivery status of an assigned order (e.g. PICKED_UP, DELIVERED, FAILED)."; }
        @Override public ToolDomain domain() { return ToolDomain.SHIPPER; }
        @Override public Set<String> allowedRoles() { return Set.of("SHIPPER"); }
        @Override public ToolRisk risk() { return ToolRisk.IMPORTANT_MUTATION; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("orderId", "status"), "properties", Map.of(
                    "orderId", Map.of("type", "integer", "description", "Order numeric ID"),
                    "status", Map.of("type", "string", "description", "Status: PICKED_UP, DELIVERED, or FAILED"),
                    "note", Map.of("type", "string", "description", "Optional status note"),
                    "failureReason", Map.of("type", "string", "description", "Reason if delivery failed")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            long orderId = input.get("orderId") instanceof Number n ? n.longValue() : Long.parseLong(String.valueOf(input.get("orderId")));
            String status = String.valueOf(input.get("status"));
            String note = input.get("note") != null ? String.valueOf(input.get("note")) : null;
            String failureReason = input.get("failureReason") != null ? String.valueOf(input.get("failureReason")) : null;

            ShipperDtos.StatusUpdateRequest req = new ShipperDtos.StatusUpdateRequest();
            req.setStatus(status);
            req.setNote(note);
            req.setFailureReason(failureReason);

            try {
                shipperService.updateOrderStatus(user, orderId, req);
                return ToolExecutionResult.mutationSuccess("Delivery status updated to " + status + " for order " + orderId + ".", null);
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to update delivery status: " + e.getMessage());
            }
        }
    }

    private static UUID requireAuth(User user) {
        if (user == null || user.getId() == null) throw new AccessDeniedException("Shipper sign-in required.");
        return user.getId();
    }
}
