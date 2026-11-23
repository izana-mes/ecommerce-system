package com.example.shop.modules.ai.agent.tool.impl;

import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.ToolDomain;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.ToolRisk;
import com.example.shop.modules.resale.repository.SupplierProductRepository;
import com.example.shop.modules.resale.service.ResaleService;
import com.example.shop.modules.supplier.dashboard.service.SupplierDashboardService;
import com.example.shop.modules.supplier.finance.service.SupplierFinanceService;
import com.example.shop.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class SupplierManagementTools {

    private final SupplierDashboardService supplierDashboard;
    private final ResaleService resaleService;
    private final SupplierProductRepository supplierProducts;
    private final SupplierFinanceService supplierFinance;

    public List<AgentTool> createTools() {
        return List.of(
                new GetSupplierOverviewTool(),
                new GetSupplierRequestsTool(),
                new ReviewResaleRequestTool(),
                new GetSupplierInventoryTool(),
                new GetSupplierFinanceTool()
        );
    }

    private class GetSupplierOverviewTool implements AgentTool {
        @Override public String name() { return "get_supplier_overview"; }
        @Override public String description() { return "Get wholesale business metrics, active offers, partnership requests and fulfillment."; }
        @Override public ToolDomain domain() { return ToolDomain.SUPPLIER; }
        @Override public Set<String> allowedRoles() { return Set.of("SUPPLIER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID supplierId = requireAuth(user);
            return ToolExecutionResult.readSuccess(supplierDashboard.getDashboard(supplierId, 30, 8));
        }
    }

    private class GetSupplierRequestsTool implements AgentTool {
        @Override public String name() { return "get_supplier_requests"; }
        @Override public String description() { return "List incoming seller partnership resale requests awaiting review."; }
        @Override public ToolDomain domain() { return ToolDomain.SUPPLIER; }
        @Override public Set<String> allowedRoles() { return Set.of("SUPPLIER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            var page = resaleService.listIncomingRequests(null, null, user, PageRequest.of(0, 20));
            return ToolExecutionResult.readSuccess(page.getContent());
        }
    }

    private class ReviewResaleRequestTool implements AgentTool {
        @Override public String name() { return "review_resale_request"; }
        @Override public String description() { return "Accept or reject a seller's resale partnership request."; }
        @Override public ToolDomain domain() { return ToolDomain.SUPPLIER; }
        @Override public Set<String> allowedRoles() { return Set.of("SUPPLIER"); }
        @Override public ToolRisk risk() { return ToolRisk.IMPORTANT_MUTATION; }
        @Override public boolean requiresApproval() { return true; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("requestId", "action"), "properties", Map.of(
                    "requestId", Map.of("type", "string", "description", "UUID of the resale request"),
                    "action", Map.of("type", "string", "description", "ACCEPT or REJECT"),
                    "note", Map.of("type", "string", "description", "Optional reason or note to seller")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            UUID reqId = UUID.fromString(String.valueOf(input.get("requestId")));
            String action = String.valueOf(input.get("action")).toUpperCase();
            String note = input.get("note") != null ? String.valueOf(input.get("note")) : "Reviewed via AI Agent";

            try {
                if ("ACCEPT".equals(action)) {
                    var res = resaleService.acceptRequest(reqId, note, user);
                    return ToolExecutionResult.mutationSuccess("Resale request accepted.", res);
                } else if ("REJECT".equals(action)) {
                    var res = resaleService.rejectRequest(reqId, note, user);
                    return ToolExecutionResult.mutationSuccess("Resale request rejected.", res);
                } else {
                    return ToolExecutionResult.failure("Invalid action: " + action + ". Must be ACCEPT or REJECT.");
                }
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to review request: " + e.getMessage());
            }
        }
    }

    private class GetSupplierInventoryTool implements AgentTool {
        @Override public String name() { return "get_supplier_inventory"; }
        @Override public String description() { return "Inspect wholesale catalog offers, available inventory, and reserved stocks."; }
        @Override public ToolDomain domain() { return ToolDomain.SUPPLIER; }
        @Override public Set<String> allowedRoles() { return Set.of("SUPPLIER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID supplierId = requireAuth(user);
            var offers = supplierProducts.findBySupplierId(supplierId, PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "createdAt"))).getContent()
                    .stream().map(o -> Map.of(
                            "offerId", o.getId(),
                            "productName", o.getProduct() != null ? o.getProduct().getProductName() : "unknown",
                            "wholesalePrice", o.getWholesalePrice() != null ? o.getWholesalePrice() : "not set",
                            "stock", o.getStockQuantity() != null ? o.getStockQuantity() : 0,
                            "reserved", o.getReservedQuantity() != null ? o.getReservedQuantity() : 0,
                            "available", Math.max(0, (o.getStockQuantity() != null ? o.getStockQuantity() : 0) - (o.getReservedQuantity() != null ? o.getReservedQuantity() : 0)),
                            "approved", Boolean.TRUE.equals(o.getApproved())
                    )).toList();
            return ToolExecutionResult.readSuccess(offers);
        }
    }

    private class GetSupplierFinanceTool implements AgentTool {
        @Override public String name() { return "get_supplier_finance"; }
        @Override public String description() { return "View the supplier's balance and recent wholesale earnings transactions."; }
        @Override public ToolDomain domain() { return ToolDomain.SUPPLIER; }
        @Override public Set<String> allowedRoles() { return Set.of("SUPPLIER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID supplierId = requireAuth(user);
            var balance = supplierFinance.getBalance(supplierId);
            var transactions = supplierFinance.getTransactions(supplierId, 0, 10);
            Map<String, Object> data = new HashMap<>();
            if (balance != null) data.put("balance", balance);
            if (transactions != null) data.put("recentTransactions", transactions);
            return ToolExecutionResult.readSuccess(data);
        }
    }

    private static UUID requireAuth(User user) {
        if (user == null || user.getId() == null) throw new AccessDeniedException("Supplier sign-in required.");
        return user.getId();
    }
}
