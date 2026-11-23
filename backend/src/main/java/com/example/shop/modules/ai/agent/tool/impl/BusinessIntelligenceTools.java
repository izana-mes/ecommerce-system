package com.example.shop.modules.ai.agent.tool.impl;

import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.ToolDomain;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.ToolRisk;
import com.example.shop.modules.order.dto.OrderHistoryItemDto;
import com.example.shop.modules.order.service.OrderService;
import com.example.shop.modules.product.dto.ProductDto;
import com.example.shop.modules.product.service.ProductService;
import com.example.shop.modules.resale.dto.SupplierCatalogProductDto;
import com.example.shop.modules.resale.service.ResaleService;
import com.example.shop.modules.seller.dashboard.dto.SellerDashboardResponse;
import com.example.shop.modules.seller.dashboard.service.SellerDashboardService;
import com.example.shop.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class BusinessIntelligenceTools {

    private final SellerDashboardService sellerDashboardService;
    private final ResaleService resaleService;
    private final ProductService productService;
    private final OrderService orderService;

    public List<AgentTool> createTools() {
        return List.of(
                new AnalyzeSellerPerformanceTool(),
                new PlanInventoryReplenishmentTool(),
                new CompareSupplierOffersTool(),
                new ExplainInsightTool(),
                new GetPlatformHealthSummaryTool()
        );
    }

    private class AnalyzeSellerPerformanceTool implements AgentTool {
        @Override public String name() { return "analyze_seller_performance"; }
        @Override public String description() { return "Analyze seller dashboard metrics including revenue, orders, cancellation rate, low stock, and top products."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "properties", Map.of(
                    "days", Map.of("type", "integer", "description", "Performance analysis window in days (default 30, max 90)")
            ));
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID sellerId = requireAuth(user);
            int days = 30;
            if (input != null && input.get("days") instanceof Number n) {
                days = Math.min(Math.max(n.intValue(), 1), 90);
            }

            SellerDashboardResponse dashboard = sellerDashboardService.getDashboard(sellerId, days, 10);
            if (dashboard == null) {
                return ToolExecutionResult.failure("Failed to retrieve seller dashboard.");
            }

            List<Map<String, Object>> topProducts = new ArrayList<>();
            if (dashboard.getTopSellingProducts() != null) {
                for (SellerDashboardResponse.TopProductPoint p : dashboard.getTopSellingProducts()) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("productName", p.getProductName());
                    item.put("soldQty", p.getSoldQty());
                    item.put("revenue", p.getRevenue());
                    topProducts.add(item);
                }
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("totalRevenue", dashboard.getTotalRevenue());
            data.put("totalOrders", dashboard.getTotalOrders());
            data.put("cancelRate", dashboard.getCancelRate());
            data.put("lowStockCount", dashboard.getLowStockCount());
            data.put("topProducts", topProducts);

            return ToolExecutionResult.readSuccess(data);
        }
    }

    private class PlanInventoryReplenishmentTool implements AgentTool {
        @Override public String name() { return "plan_inventory_replenishment"; }
        @Override public String description() { return "Find low-stock owned products and suggest supplier offers for replenishment."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "properties", Map.of());
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            UUID sellerId = requireAuth(user);
            List<ProductDto> owned = productService.listProductsOwnedBySeller(sellerId);
            List<Map<String, Object>> proposals = new ArrayList<>();

            if (owned != null) {
                List<ProductDto> lowStock = owned.stream()
                        .filter(p -> p.getStockQuantity() != null && p.getStockQuantity() < 10)
                        .limit(5)
                        .toList();

                for (ProductDto p : lowStock) {
                    String query = p.getProductName();
                    Page<SupplierCatalogProductDto> page = resaleService.browseSupplierCatalog(
                            null, null, query, null, null, user, PageRequest.of(0, 3)
                    );

                    List<Map<String, Object>> supplierOffers = new ArrayList<>();
                    if (page != null && page.getContent() != null) {
                        for (SupplierCatalogProductDto dto : page.getContent()) {
                            Map<String, Object> offer = new LinkedHashMap<>();
                            offer.put("supplierProductId", dto.getSupplierProductId());
                            offer.put("productName", dto.getProductName());
                            offer.put("wholesalePrice", dto.getWholesalePrice());
                            offer.put("stockQuantity", dto.getStockQuantity());
                            offer.put("minimumOrderQuantity", dto.getMinimumOrderQuantity());
                            offer.put("supplierDisplayName", dto.getSupplierDisplayName());
                            supplierOffers.add(offer);
                        }
                    }

                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("productName", p.getProductName());
                    item.put("currentStock", p.getStockQuantity());
                    item.put("supplierOffers", supplierOffers);
                    proposals.add(item);
                }
            }

            return ToolExecutionResult.readSuccess(proposals);
        }
    }

    private class CompareSupplierOffersTool implements AgentTool {
        @Override public String name() { return "compare_supplier_offers"; }
        @Override public String description() { return "Compare wholesale supplier catalog offers by keywords."; }
        @Override public ToolDomain domain() { return ToolDomain.SELLER; }
        @Override public Set<String> allowedRoles() { return Set.of("SELLER", "SUPPLIER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("keywords"), "properties", Map.of(
                    "keywords", Map.of("type", "array", "items", Map.of("type", "string"), "description", "Keywords to search supplier offers for")
            ));
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            Object rawKw = input != null ? input.get("keywords") : null;
            if (!(rawKw instanceof List<?> kwList) || kwList.isEmpty()) {
                return ToolExecutionResult.failure("keywords must be a non-empty list of search terms.");
            }

            List<SupplierCatalogProductDto> allOffers = new ArrayList<>();
            for (Object item : kwList) {
                if (item == null) continue;
                String kw = String.valueOf(item).trim();
                if (kw.isBlank() || "null".equalsIgnoreCase(kw)) continue;
                Page<SupplierCatalogProductDto> page = resaleService.browseSupplierCatalog(
                        null, null, kw, null, null, user, PageRequest.of(0, 3)
                );
                if (page != null && page.getContent() != null) {
                    allOffers.addAll(page.getContent());
                }
            }

            return ToolExecutionResult.readSuccess(allOffers);
        }
    }

    private class ExplainInsightTool implements AgentTool {
        @Override public String name() { return "explain_insight"; }
        @Override public String description() { return "Explain an insight with business reasoning and recommended next steps."; }
        @Override public ToolDomain domain() { return ToolDomain.CROSS_DOMAIN; }
        @Override public Set<String> allowedRoles() {
            return Set.of("USER", "CUSTOMER", "SELLER", "SUPPLIER", "SHIPPER", "ADMIN", "EMPLOYEE", "STAFF");
        }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "properties", Map.of(
                    "title", Map.of("type", "string", "description", "Insight title"),
                    "summary", Map.of("type", "string", "description", "Insight summary"),
                    "evidence", Map.of("type", "string", "description", "Supporting evidence or data points")
            ));
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            String summary = input != null && input.get("summary") != null ? String.valueOf(input.get("summary")) : "No summary provided";
            Object evidenceObj = input != null ? input.get("evidence") : null;
            String evidence = (evidenceObj != null && !String.valueOf(evidenceObj).isBlank()) ? String.valueOf(evidenceObj) : "N/A";

            String explanation = "Why this matters: " + summary + ". Supporting evidence: " + evidence + ". Recommended: review this insight and take action.";
            return ToolExecutionResult.readSuccess(Map.of("explanation", explanation));
        }
    }

    private class GetPlatformHealthSummaryTool implements AgentTool {
        @Override public String name() { return "get_platform_health_summary"; }
        @Override public String description() { return "Get platform health snapshot including inventory health, low stock items, and pending orders."; }
        @Override public ToolDomain domain() { return ToolDomain.ADMIN; }
        @Override public Set<String> allowedRoles() { return Set.of("ADMIN", "EMPLOYEE", "STAFF"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "properties", Map.of());
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            Map<String, Object> inventoryHealth = productService.getInventoryHealth(10);
            List<OrderHistoryItemDto> queue = orderService.getFulfillmentQueue(user, 100);

            long pendingOrders = 0;
            if (queue != null) {
                pendingOrders = queue.stream()
                        .filter(o -> o.getOrderStatus() != null && "PENDING".equalsIgnoreCase(o.getOrderStatus()))
                        .count();
            }

            Object lowStockItems = inventoryHealth != null ? inventoryHealth.get("lowStockItems") : List.of();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("lowStockItems", lowStockItems != null ? lowStockItems : List.of());
            result.put("pendingOrders", pendingOrders);
            result.put("inventoryHealth", inventoryHealth != null ? inventoryHealth : Map.of());

            return ToolExecutionResult.readSuccess(result);
        }
    }

    private static UUID requireAuth(User user) {
        if (user == null || user.getId() == null) {
            throw new AccessDeniedException("User authentication required.");
        }
        return user.getId();
    }
}
