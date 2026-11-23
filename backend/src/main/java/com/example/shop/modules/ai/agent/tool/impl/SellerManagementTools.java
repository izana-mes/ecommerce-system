package com.example.shop.modules.ai.agent.tool.impl;

import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.ToolDomain;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.ToolRisk;
import com.example.shop.modules.product.dto.ProductDto;
import com.example.shop.modules.productapproval.service.ProductChangeRequestService;
import com.example.shop.modules.resale.dto.SubmitResaleRequestDto;
import com.example.shop.modules.resale.repository.SellerProductAllocationRepository;
import com.example.shop.modules.resale.service.ResaleService;
import com.example.shop.modules.seller.catalog.service.SellerCatalogService;
import com.example.shop.modules.seller.dashboard.service.SellerDashboardService;
import com.example.shop.modules.seller.finance.service.SellerFinanceService;
import com.example.shop.modules.seller.order.service.SellerOrderService;
import com.example.shop.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;

@Component
@RequiredArgsConstructor
public class SellerManagementTools {

    private final SellerDashboardService sellerDashboard;
    private final SellerOrderService sellerOrders;
    private final SellerCatalogService sellerCatalog;
    private final ResaleService resaleService;
    private final SellerProductAllocationRepository allocationRepo;
    private final ProductChangeRequestService changeRequestService;
    private final SellerFinanceService sellerFinance;

    public List<AgentTool> createTools() {
        return List.of(
                new GetSellerOverviewTool(),
                new GetSellerOrdersTool(),
                new SearchSupplierOffersTool(),
                new CreateResaleRequestTool(),
                new GetSellerAllocationsTool(),
                new DraftProductDescriptionTool(),
                new RequestProductCreationTool(),
                new GetSellerFinanceTool()
        );
    }

    private class GetSellerOverviewTool implements AgentTool {
        @Override public String name() { return "get_seller_overview"; }
        @Override public String description() { return "Get seller store sales performance, low-stock items, orders and listing counts."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID sellerId = requireAuth(user);
            var d = sellerDashboard.getDashboard(sellerId, 30, 5);
            return ToolExecutionResult.readSuccess(d);
        }
    }

    private class GetSellerOrdersTool implements AgentTool {
        @Override public String name() { return "get_seller_orders"; }
        @Override public String description() { return "Get recent customer order lines for products sold by this seller."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID sellerId = requireAuth(user);
            var orders = sellerOrders.listOrdersForSeller(sellerId, 20, null);
            return ToolExecutionResult.readSuccess(orders);
        }
    }

    private class SearchSupplierOffersTool implements AgentTool {
        @Override public String name() { return "search_supplier_offers"; }
        @Override public String description() { return "Browse active wholesale supplier catalog products eligible for resale."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "properties", Map.of(
                    "query", Map.of("type", "string", "description", "Keywords for product search"),
                    "category", Map.of("type", "string", "description", "Optional category filter")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            String q = String.valueOf(input.getOrDefault("query", ""));
            String cat = input.get("category") != null ? String.valueOf(input.get("category")) : null;
            var page = resaleService.browseSupplierCatalog(null, cat, q, null, null, user, PageRequest.of(0, 10, Sort.by("productName")));
            return ToolExecutionResult.readSuccess(page.getContent());
        }
    }

    private class CreateResaleRequestTool implements AgentTool {
        @Override public String name() { return "create_resale_request"; }
        @Override public String description() { return "Submit a formal partnership resale request to a supplier for a wholesale product."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.IMPORTANT_MUTATION; }
        @Override public boolean requiresApproval() { return true; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("supplierProductId", "proposedRetailPrice"), "properties", Map.of(
                    "supplierProductId", Map.of("type", "string", "description", "Supplier product ID"),
                    "proposedRetailPrice", Map.of("type", "number", "description", "Proposed retail selling price"),
                    "proposalMessage", Map.of("type", "string", "description", "Message to supplier explaining retail plan")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            String prodId = String.valueOf(input.get("supplierProductId"));
            Double price = input.get("proposedRetailPrice") instanceof Number n ? n.doubleValue() : 0.0;
            String msg = input.get("proposalMessage") != null ? String.valueOf(input.get("proposalMessage")) : "AI-assisted resale partnership request";

            SubmitResaleRequestDto dto = SubmitResaleRequestDto.builder()
                    .supplierProductId(prodId)
                    .proposedRetailPrice(BigDecimal.valueOf(price))
                    .proposalMessage(msg)
                    .build();

            try {
                var res = resaleService.submitRequest(dto, user);
                return ToolExecutionResult.mutationSuccess("Resale partnership request submitted successfully.", res);
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to submit resale request: " + e.getMessage());
            }
        }
    }

    private class GetSellerAllocationsTool implements AgentTool {
        @Override public String name() { return "get_seller_allocations"; }
        @Override public String description() { return "View inventory allocations from suppliers: allocated, sold, reserved, and remaining stock."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID sellerId = requireAuth(user);
            var allocs = allocationRepo.findActiveForSeller(sellerId).stream().map(a -> Map.of(
                    "allocationId", a.getId(),
                    "productName", a.getSupplierOffer() != null && a.getSupplierOffer().getProduct() != null ? a.getSupplierOffer().getProduct().getProductName() : "unknown",
                    "allocatedQuantity", a.getAllocatedQuantity(),
                    "soldQuantity", a.getSoldQuantity(),
                    "reservedQuantity", a.getReservedQuantity(),
                    "remainingQuantity", Math.max(0, a.getAllocatedQuantity() - a.getSoldQuantity() - a.getReservedQuantity())
            )).toList();
            return ToolExecutionResult.readSuccess(allocs);
        }
    }

    private class DraftProductDescriptionTool implements AgentTool {
        @Override public String name() { return "draft_product_description"; }
        @Override public String description() { return "Draft an engaging marketing description based strictly on owned product facts."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productId"), "properties", Map.of(
                    "productId", Map.of("type", "string", "description", "ID of owned product")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID sellerId = requireAuth(user);
            String prodId = String.valueOf(input.get("productId"));
            var owned = sellerCatalog.listSellerProducts(sellerId, prodId);
            if (owned.isEmpty()) {
                return ToolExecutionResult.failure("Product not found or not owned by authenticated seller.");
            }
            ProductDto p = owned.get(0);
            String draft = String.format("Elevate your style with %s by %s. Designed with premium materials for the %s collection, offering timeless elegance and comfort.",
                    p.getProductName(), p.getBrand() != null ? p.getBrand() : "our brand", p.getCategory() != null ? p.getCategory() : "fashion");
            return ToolExecutionResult.readSuccess(Map.of("productId", p.getProductID(), "productName", p.getProductName(), "suggestedDescription", draft));
        }
    }

    private class RequestProductCreationTool implements AgentTool {
        @Override public String name() { return "request_product_creation"; }
        @Override public String description() { return "Submit a new product creation request for admin moderation approval."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.IMPORTANT_MUTATION; }
        @Override public boolean requiresApproval() { return true; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productName", "category", "price", "stockQuantity"), "properties", Map.of(
                    "productName", Map.of("type", "string", "description", "Product name"),
                    "category", Map.of("type", "string", "description", "Product category"),
                    "brand", Map.of("type", "string", "description", "Brand name"),
                    "price", Map.of("type", "number", "description", "Retail price"),
                    "stockQuantity", Map.of("type", "integer", "description", "Initial inventory quantity"),
                    "description", Map.of("type", "string", "description", "Product description")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            ProductDto dto = new ProductDto();
            dto.setProductName(String.valueOf(input.get("productName")));
            dto.setCategory(String.valueOf(input.get("category")));
            if (input.get("brand") != null) dto.setBrand(String.valueOf(input.get("brand")));
            if (input.get("sku") != null) dto.setSku(String.valueOf(input.get("sku")));
            if (input.get("price") instanceof Number n) dto.setProductPrice(n.doubleValue());
            if (input.get("stockQuantity") instanceof Number n) dto.setStockQuantity(n.intValue());

            try {
                var changeReq = changeRequestService.requestCreate(dto, user);
                return ToolExecutionResult.mutationSuccess("Product creation request submitted for admin moderation.", changeReq);
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to submit product change request: " + e.getMessage());
            }
        }
    }

    private class GetSellerFinanceTool implements AgentTool {
        @Override public String name() { return "get_seller_finance"; }
        @Override public String description() { return "Get seller balance, pending revenue, and recent transaction history."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID sellerId = requireAuth(user);
            var balance = sellerFinance.getBalance(sellerId);
            var transactions = sellerFinance.getTransactions(sellerId, 0, 10);
            Map<String, Object> data = new HashMap<>();
            if (balance != null) data.put("balance", balance);
            if (transactions != null) data.put("recentTransactions", transactions);
            return ToolExecutionResult.readSuccess(data);
        }
    }

    private static UUID requireAuth(User user) {
        if (user == null || user.getId() == null) {
            throw new AccessDeniedException("Seller sign-in required.");
        }
        return user.getId();
    }
}
