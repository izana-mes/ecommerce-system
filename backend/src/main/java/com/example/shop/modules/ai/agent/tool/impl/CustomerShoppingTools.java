package com.example.shop.modules.ai.agent.tool.impl;

import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.ToolDomain;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.ToolRisk;
import com.example.shop.modules.ai.dto.AiProductDto;
import com.example.shop.modules.cart.dto.CartAddRequest;
import com.example.shop.modules.cart.dto.CartItemDto;
import com.example.shop.modules.cart.service.CartService;
import com.example.shop.modules.order.dto.OrderHistoryItemDto;
import com.example.shop.modules.order.service.OrderService;
import com.example.shop.modules.product.dto.ProductDto;
import com.example.shop.modules.product.service.ProductService;
import com.example.shop.modules.review.service.ProductReviewService;
import com.example.shop.modules.user.entity.User;
import com.example.shop.modules.wishlist.dto.WishlistItemDto;
import com.example.shop.modules.wishlist.service.WishlistService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.util.*;

@Component
@RequiredArgsConstructor
public class CustomerShoppingTools {

    private final ProductService productService;
    private final CartService cartService;
    private final WishlistService wishlistService;
    private final OrderService orderService;
    private final ProductReviewService reviewService;

    public List<AgentTool> createTools() {
        return List.of(
                new SearchProductsTool(),
                new GetProductDetailsTool(),
                new GetMyCartTool(),
                new AddToCartTool(),
                new RemoveFromCartTool(),
                new GetMyWishlistTool(),
                new AddToWishlistTool(),
                new PrepareCheckoutSummaryTool(),
                new GetMyOrdersTool(),
                new GetProductReviewsTool()
        );
    }

    private class SearchProductsTool implements AgentTool {
        @Override public String name() { return "search_products"; }
        @Override public String description() { return "Search public catalog by keyword, style, category, or budget."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "properties", Map.of(
                    "query", Map.of("type", "string", "description", "Keywords, product name or style"),
                    "category", Map.of("type", "string", "description", "Optional category filter"),
                    "maxPrice", Map.of("type", "number", "description", "Optional maximum budget")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            String query = String.valueOf(input.getOrDefault("query", ""));
            List<ProductDto> list = productService.searchProducts(query);
            Double maxPrice = input.get("maxPrice") instanceof Number n ? n.doubleValue() : null;
            String cat = input.get("category") != null ? String.valueOf(input.get("category")).trim().toLowerCase() : null;

            List<ProductDto> filtered = list.stream()
                    .filter(p -> Boolean.TRUE.equals(p.getActive()))
                    .filter(p -> maxPrice == null || (p.getProductPrice() != null && p.getProductPrice() <= maxPrice))
                    .filter(p -> cat == null || (p.getCategory() != null && p.getCategory().toLowerCase().contains(cat)))
                    .limit(8)
                    .toList();

            List<AiProductDto> dtos = filtered.stream().map(CustomerShoppingTools::toAiDto).toList();
            return ToolExecutionResult.readSuccess(Map.of("totalFound", filtered.size(), "items", filtered), dtos);
        }
    }

    private class GetProductDetailsTool implements AgentTool {
        @Override public String name() { return "get_product_details"; }
        @Override public String description() { return "Retrieve verified details, available stock, variants and pricing for a product ID."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() {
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
            String id = String.valueOf(rawId).trim();
            try {
                ProductDto p = productService.getProductForViewer(id, user);
                if (p == null || !Boolean.TRUE.equals(p.getActive())) {
                    return ToolExecutionResult.failure("Product not found or currently unavailable.");
                }
                return ToolExecutionResult.readSuccess(p, List.of(toAiDto(p)));
            } catch (Exception e) {
                return ToolExecutionResult.failure("Could not retrieve product: " + e.getMessage());
            }
        }
    }

    private class GetMyCartTool implements AgentTool {
        @Override public String name() { return "get_my_cart"; }
        @Override public String description() { return "View items currently in the signed-in customer's shopping cart."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            List<CartItemDto> items = cartService.getCart(user);
            double total = items.stream().mapToDouble(i -> (i.getProductPrice() != null ? i.getProductPrice() : 0.0) * i.getQuantity()).sum();
            return ToolExecutionResult.readSuccess(Map.of("itemCount", items.size(), "totalAmount", total, "items", items));
        }
    }

    private class AddToCartTool implements AgentTool {
        @Override public String name() { return "add_to_cart"; }
        @Override public String description() { return "Add an item to the authenticated customer's shopping cart."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.LOW_IMPACT_MUTATION; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productId"), "properties", Map.of(
                    "productId", Map.of("type", "string", "description", "ID of the product to add"),
                    "quantity", Map.of("type", "integer", "description", "Quantity to add (default 1)"),
                    "color", Map.of("type", "string", "description", "Optional variant color"),
                    "size", Map.of("type", "string", "description", "Optional variant size")
            ));
        }
        @Override
        public boolean isAlreadyEffected(Map<String, Object> input, User user) {
            if (user == null) return false;
            Object rawId = input != null ? input.get("productId") : null;
            if (rawId == null) return false;
            String productId = String.valueOf(rawId).trim();
            try {
                var cart = cartService.getCart(user);
                return cart != null && cart.stream().anyMatch(item -> productId.equals(item.getProductID()));
            } catch (Exception e) {
                return false;
            }
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            Object rawId = input != null ? input.get("productId") : null;
            if (rawId == null || "null".equalsIgnoreCase(String.valueOf(rawId).trim()) || String.valueOf(rawId).isBlank()) {
                return ToolExecutionResult.failure("productId is required.");
            }
            String productId = String.valueOf(rawId).trim();
            int quantity = input.get("quantity") instanceof Number n ? n.intValue() : 1;
            String color = input.get("color") != null ? String.valueOf(input.get("color")) : null;
            String size = input.get("size") != null ? String.valueOf(input.get("size")) : null;

            CartAddRequest req = new CartAddRequest();
            req.setProductID(productId);

            try {
                CartItemDto added = cartService.addToCart(user, req);
                if (quantity > 1) {
                    added = cartService.updateQuantity(user, productId, quantity);
                }
                return ToolExecutionResult.mutationSuccess("Added " + quantity + " item(s) to cart.", added);
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to add to cart: " + e.getMessage());
            }
        }
    }

    private class RemoveFromCartTool implements AgentTool {
        @Override public String name() { return "remove_from_cart"; }
        @Override public String description() { return "Remove an item from the customer's shopping cart."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.LOW_IMPACT_MUTATION; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productId"), "properties", Map.of(
                    "productId", Map.of("type", "string", "description", "ID of the product to remove")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            String productId = String.valueOf(input.get("productId"));
            try {
                cartService.removeFromCart(user, productId);
                return ToolExecutionResult.mutationSuccess("Removed item from cart.", Map.of("productId", productId));
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to remove item: " + e.getMessage());
            }
        }
    }

    private class GetMyWishlistTool implements AgentTool {
        @Override public String name() { return "get_my_wishlist"; }
        @Override public String description() { return "Get saved items from the customer's wishlist."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            List<WishlistItemDto> items = wishlistService.getWishlist(user);
            return ToolExecutionResult.readSuccess(Map.of("itemCount", items.size(), "items", items));
        }
    }

    private class AddToWishlistTool implements AgentTool {
        @Override public String name() { return "add_to_wishlist"; }
        @Override public String description() { return "Save a product to the customer's wishlist."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.LOW_IMPACT_MUTATION; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productId"), "properties", Map.of(
                    "productId", Map.of("type", "string", "description", "ID of the product to save")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            String productId = String.valueOf(input.get("productId"));
            WishlistItemDto dto = new WishlistItemDto();
            dto.setProductID(productId);
            try {
                WishlistItemDto res = wishlistService.addToWishlist(user, dto);
                return ToolExecutionResult.mutationSuccess("Added product to wishlist.", res);
            } catch (Exception e) {
                return ToolExecutionResult.failure("Failed to save to wishlist: " + e.getMessage());
            }
        }
    }

    private class PrepareCheckoutSummaryTool implements AgentTool {
        @Override public String name() { return "prepare_checkout_summary"; }
        @Override public String description() { return "Inspect cart health, stock availability, subtotal and calculate checkout summary."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            var health = cartService.getCheckoutHealth(user);
            List<CartItemDto> cart = cartService.getCart(user);
            double subtotal = cart.stream().mapToDouble(i -> (i.getProductPrice() != null ? i.getProductPrice() : 0.0) * i.getQuantity()).sum();
            double shippingEstimate = subtotal > 500000.0 ? 0.0 : 30000.0;
            double grandTotal = subtotal + shippingEstimate;

            return ToolExecutionResult.readSuccess(Map.of(
                    "canCheckout", Boolean.TRUE.equals(health.getCanCheckout()),
                    "invalidItems", health.getInvalidItems() != null ? health.getInvalidItems() : List.of(),
                    "itemCount", cart.size(),
                    "subtotal", subtotal,
                    "estimatedShippingFee", shippingEstimate,
                    "grandTotal", grandTotal,
                    "items", cart
            ));
        }
    }

    private class GetMyOrdersTool implements AgentTool {
        @Override public String name() { return "get_my_orders"; }
        @Override public String description() { return "List recent orders and shipment statuses for the signed-in customer."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() { return Map.of("type", "object", "properties", Map.of()); }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            requireAuth(user);
            List<OrderHistoryItemDto> orders = orderService.getMyOrders(user, 5);
            return ToolExecutionResult.readSuccess(Map.of("totalOrders", orders.size(), "orders", orders));
        }
    }

    private class GetProductReviewsTool implements AgentTool {
        @Override public String name() { return "get_product_reviews"; }
        @Override public String description() { return "Get verified reviews and feedback for a product."; }
        @Override public ToolDomain domain() { return ToolDomain.CUSTOMER; }
        @Override public Set<String> allowedRoles() { return Set.of("USER", "CUSTOMER"); }
        @Override public ToolRisk risk() { return ToolRisk.READ_ONLY; }
        @Override public Map<String, Object> inputSchema() {
            return Map.of("type", "object", "required", List.of("productId"), "properties", Map.of(
                    "productId", Map.of("type", "string", "description", "ID of the product")
            ));
        }
        @Override
        public ToolExecutionResult execute(Map<String, Object> input, User user) {
            String id = String.valueOf(input.get("productId"));
            var revs = reviewService.getReviews(id, 10, user);
            return ToolExecutionResult.readSuccess(revs);
        }
    }

    private static void requireAuth(User user) {
        if (user == null || user.getId() == null) {
            throw new AccessDeniedException("Sign in is required to perform customer operations.");
        }
    }

    private static AiProductDto toAiDto(ProductDto p) {
        int stock = p.getStockQuantity() != null ? p.getStockQuantity() : 0;
        return new AiProductDto(
                p.getProductID(),
                p.getProductName(),
                p.getCategory(),
                p.getProductReviews(),
                p.getProductPrice(),
                stock,
                stock > 0,
                p.getFrontImg()
        );
    }
}
