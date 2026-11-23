package com.example.shop.modules.ai.agent.tool.impl;

import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.ToolDomain;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.ToolRisk;
import com.example.shop.modules.order.dto.OrderHistoryItemDto;
import com.example.shop.modules.order.service.OrderService;
import com.example.shop.modules.product.dto.ProductDto;
import com.example.shop.modules.product.service.ProductService;
import com.example.shop.modules.review.dto.ProductReviewSummaryDto;
import com.example.shop.modules.review.service.ProductReviewService;
import com.example.shop.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class AdvancedShoppingTools {

    private final ProductService productService;
    private final ProductReviewService reviewService;
    private final OrderService orderService;

    public List<AgentTool> createTools() {
        return List.of(
                new CompareProductsTool(),
                new SummarizeProductReviewsTool(),
                new FindSimilarProductsTool(),
                new SuggestOutfitCombinationTool(),
                new GetOrderSummaryTool()
        );
    }

    private class CompareProductsTool implements AgentTool {
        @Override public String name() { return "compare_products"; }
        @Override public String description() { return "Compare two or more products side-by-side by product IDs."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productIds"), "properties", Map.of(
                    "productIds", Map.of("type", "array", "items", Map.of("type", "string"), "description", "List of product IDs to compare")
            ));
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            Object rawIds = input != null ? input.get("productIds") : null;
            if (!(rawIds instanceof List<?> list) || list.isEmpty()) {
                return ToolExecutionResult.failure("Need at least 2 valid product IDs to compare.");
            }

            List<Map<String, Object>> results = new ArrayList<>();
            for (Object idObj : list) {
                if (idObj == null) continue;
                String id = String.valueOf(idObj).trim();
                if (id.isBlank() || "null".equalsIgnoreCase(id)) continue;
                try {
                    ProductDto p = productService.getProductForViewer(id, user);
                    if (p != null) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("id", p.getProductID());
                        item.put("name", p.getProductName());
                        item.put("price", p.getProductPrice());
                        item.put("stockQuantity", p.getStockQuantity());
                        item.put("category", p.getCategory());
                        results.add(item);
                    }
                } catch (Exception ignored) {
                    // Skip on error
                }
            }

            if (results.size() < 2) {
                return ToolExecutionResult.failure("Need at least 2 valid product IDs to compare.");
            }
            return ToolExecutionResult.readSuccess(results);
        }
    }

    private class SummarizeProductReviewsTool implements AgentTool {
        @Override public String name() { return "summarize_product_reviews"; }
        @Override public String description() { return "Summarize reviews for a product including average rating and review count."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productId"), "properties", Map.of(
                    "productId", Map.of("type", "string", "description", "Product unique identifier")
            ));
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            Object rawId = input != null ? input.get("productId") : null;
            if (rawId == null || "null".equalsIgnoreCase(String.valueOf(rawId).trim()) || String.valueOf(rawId).isBlank()) {
                return ToolExecutionResult.failure("productId is required.");
            }
            String productId = String.valueOf(rawId).trim();
            ProductReviewSummaryDto summary = reviewService.getReviews(productId, 50, user);
            if (summary == null) {
                return ToolExecutionResult.failure("No reviews found.");
            }

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("productId", productId);
            data.put("averageRating", summary.getAverageRating() != null ? summary.getAverageRating() : 0.0);
            data.put("reviewCount", summary.getReviewCount() != null ? summary.getReviewCount() : 0);
            return ToolExecutionResult.readSuccess(data);
        }
    }

    private class FindSimilarProductsTool implements AgentTool {
        @Override public String name() { return "find_similar_products"; }
        @Override public String description() { return "Find products in the same category and similar price range."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productId"), "properties", Map.of(
                    "productId", Map.of("type", "string", "description", "Source product unique identifier"),
                    "maxResults", Map.of("type", "integer", "description", "Maximum results to return (default 5, max 10)")
            ));
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            Object rawId = input != null ? input.get("productId") : null;
            if (rawId == null || "null".equalsIgnoreCase(String.valueOf(rawId).trim()) || String.valueOf(rawId).isBlank()) {
                return ToolExecutionResult.failure("productId is required.");
            }
            String productId = String.valueOf(rawId).trim();
            int maxResults = 5;
            if (input.get("maxResults") instanceof Number n) {
                maxResults = Math.min(Math.max(n.intValue(), 1), 10);
            }

            ProductDto source;
            try {
                source = productService.getProductForViewer(productId, user);
            } catch (Exception e) {
                return ToolExecutionResult.failure("Product not found: " + productId);
            }
            if (source == null) {
                return ToolExecutionResult.failure("Product not found: " + productId);
            }

            String category = source.getCategory();
            if (category == null || category.isBlank()) {
                return ToolExecutionResult.readSuccess(List.of());
            }

            List<ProductDto> matching = productService.searchProducts(category);
            Double sourcePrice = source.getProductPrice();
            List<Map<String, Object>> similar = (matching != null ? matching.stream() : java.util.stream.Stream.<ProductDto>empty())
                    .filter(p -> p.getProductID() != null && !p.getProductID().equalsIgnoreCase(productId))
                    .filter(p -> Boolean.TRUE.equals(p.getActive()))
                    .sorted(Comparator.comparingDouble(p -> {
                        if (sourcePrice == null || p.getProductPrice() == null) return 0.0;
                        return Math.abs(p.getProductPrice() - sourcePrice);
                    }))
                    .limit(maxResults)
                    .map(p -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("id", p.getProductID());
                        m.put("name", p.getProductName());
                        m.put("price", p.getProductPrice());
                        m.put("category", p.getCategory());
                        return m;
                    })
                    .toList();

            return ToolExecutionResult.readSuccess(similar);
        }
    }

    private class SuggestOutfitCombinationTool implements AgentTool {
        @Override public String name() { return "suggest_outfit_combination"; }
        @Override public String description() { return "Given a product, suggest complementary outfit items from accessories and shoes."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productId"), "properties", Map.of(
                    "productId", Map.of("type", "string", "description", "Base product ID to build outfit around")
            ));
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            Object rawId = input != null ? input.get("productId") : null;
            if (rawId == null || "null".equalsIgnoreCase(String.valueOf(rawId).trim()) || String.valueOf(rawId).isBlank()) {
                return ToolExecutionResult.failure("productId is required.");
            }
            String productId = String.valueOf(rawId).trim();

            ProductDto baseProduct;
            try {
                baseProduct = productService.getProductForViewer(productId, user);
            } catch (Exception e) {
                return ToolExecutionResult.failure("Product not found: " + productId);
            }
            if (baseProduct == null) {
                return ToolExecutionResult.failure("Product not found: " + productId);
            }

            List<ProductDto> accessories = productService.searchProducts("accessories");
            List<ProductDto> shoes = productService.searchProducts("shoes");
            List<ProductDto> candidates = new ArrayList<>();
            if (accessories != null) candidates.addAll(accessories);
            if (shoes != null) candidates.addAll(shoes);

            Set<String> seenIds = new HashSet<>();
            List<Map<String, Object>> suggestions = new ArrayList<>();
            for (ProductDto p : candidates) {
                if (p == null || p.getProductID() == null) continue;
                if (p.getProductID().equalsIgnoreCase(productId)) continue;
                if (!Boolean.TRUE.equals(p.getActive())) continue;
                if (seenIds.add(p.getProductID())) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", p.getProductID());
                    m.put("name", p.getProductName());
                    m.put("price", p.getProductPrice());
                    m.put("category", p.getCategory());
                    suggestions.add(m);
                    if (suggestions.size() >= 3) break;
                }
            }

            if (suggestions.isEmpty()) {
                return new ToolExecutionResult(true, "No complementary items found.", List.of(), List.of(), Map.of(), false, null);
            }
            return ToolExecutionResult.readSuccess(suggestions);
        }
    }

    private class GetOrderSummaryTool implements AgentTool {
        @Override public String name() { return "get_order_summary"; }
        @Override public String description() { return "Fetch customer's recent order history summary with status and amounts."; }
        @Override public ToolDomain domain() { return ToolDomain.CROSS_DOMAIN; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER", "SELLER", "ADMIN"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public boolean isAlreadyEffected(Map<String, Object> input, User user) { return false; }
        @Override
        public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "properties", Map.of(
                    "limit", Map.of("type", "integer", "description", "Maximum orders to retrieve (default 10, max 20)")
            ));
        }

        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            if (user == null) {
                throw new AccessDeniedException("Authentication required to view orders.");
            }
            int limit = 10;
            if (input != null && input.get("limit") instanceof Number n) {
                limit = Math.min(Math.max(n.intValue(), 1), 20);
            }

            List<OrderHistoryItemDto> orders = orderService.getMyOrders(user, limit);
            List<Map<String, Object>> result = new ArrayList<>();
            if (orders != null) {
                for (OrderHistoryItemDto o : orders) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("orderNumber", o.getOrderNumber());
                    m.put("status", o.getOrderStatus());
                    m.put("totalAmount", o.getTotalAmount());
                    m.put("createdAt", o.getCreatedAt());
                    result.add(m);
                }
            }
            return ToolExecutionResult.readSuccess(result);
        }
    }
}
