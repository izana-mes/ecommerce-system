package com.example.shop.modules.ai.agent;

import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.impl.AdvancedShoppingTools;
import com.example.shop.modules.order.dto.OrderHistoryItemDto;
import com.example.shop.modules.order.service.OrderService;
import com.example.shop.modules.product.dto.ProductDto;
import com.example.shop.modules.product.service.ProductService;
import com.example.shop.modules.review.dto.ProductReviewSummaryDto;
import com.example.shop.modules.review.service.ProductReviewService;
import com.example.shop.modules.role.entity.Role;
import com.example.shop.modules.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdvancedShoppingToolsTest {

    @Mock
    private ProductService productService;

    @Mock
    private ProductReviewService reviewService;

    @Mock
    private OrderService orderService;

    private AdvancedShoppingTools toolsComponent;
    private Map<String, AgentTool> toolsByName;
    private User customer;

    @BeforeEach
    void setUp() {
        toolsComponent = new AdvancedShoppingTools(productService, reviewService, orderService);
        toolsByName = new HashMap<>();
        for (AgentTool tool : toolsComponent.createTools()) {
            toolsByName.put(tool.name(), tool);
        }

        customer = new User();
        customer.setId(UUID.randomUUID());
        customer.setEmail("shopper@example.com");
        Role r = new Role();
        r.setName("CUSTOMER");
        customer.setRoles(List.of(r));
    }

    @Test
    @DisplayName("compare_products returns side-by-side comparison of valid products")
    void compareProducts_returnsBothProducts() {
        AgentTool tool = toolsByName.get("compare_products");
        assertThat(tool).isNotNull();

        ProductDto p1 = new ProductDto();
        p1.setProductID("prod-1");
        p1.setProductName("Silk Blouse");
        p1.setProductPrice(450000.0);
        p1.setStockQuantity(15);
        p1.setCategory("Tops");
        p1.setActive(true);

        ProductDto p2 = new ProductDto();
        p2.setProductID("prod-2");
        p2.setProductName("Cotton Shirt");
        p2.setProductPrice(320000.0);
        p2.setStockQuantity(8);
        p2.setCategory("Tops");
        p2.setActive(true);

        when(productService.getProductForViewer("prod-1", customer)).thenReturn(p1);
        when(productService.getProductForViewer("prod-2", customer)).thenReturn(p2);

        ToolExecutionResult result = tool.execute(Map.of("productIds", List.of("prod-1", "prod-2")), customer);

        assertThat(result.success()).isTrue();
        assertThat(result.data()).isInstanceOf(List.class);
        List<?> list = (List<?>) result.data();
        assertThat(list).hasSize(2);
    }

    @Test
    @DisplayName("compare_products with empty or insufficient inputs fails gracefully")
    void compareProducts_emptyInput_returnsFailure() {
        AgentTool tool = toolsByName.get("compare_products");
        assertThat(tool).isNotNull();

        ToolExecutionResult res1 = tool.execute(Map.of("productIds", List.of()), customer);
        assertThat(res1.success()).isFalse();
        assertThat(res1.message()).contains("Need at least 2");

        ToolExecutionResult res2 = tool.execute(Map.of("productIds", List.of("prod-1")), customer);
        assertThat(res2.success()).isFalse();
    }

    @Test
    @DisplayName("summarize_product_reviews returns average rating and review summary")
    void summarizeReviews_returnsAverageRating() {
        AgentTool tool = toolsByName.get("summarize_product_reviews");
        assertThat(tool).isNotNull();

        ProductReviewSummaryDto summary = ProductReviewSummaryDto.builder()
                .productID("prod-1")
                .averageRating(4.5)
                .reviewCount(12)
                .reviews(List.of())
                .build();

        when(reviewService.getReviews(eq("prod-1"), eq(50), any())).thenReturn(summary);

        ToolExecutionResult result = tool.execute(Map.of("productId", "prod-1"), customer);

        assertThat(result.success()).isTrue();
        assertThat(result.data()).isInstanceOf(Map.class);
        Map<?, ?> map = (Map<?, ?>) result.data();
        assertThat(map.get("averageRating")).isEqualTo(4.5);
        assertThat(map.get("reviewCount")).isEqualTo(12);
    }

    @Test
    @DisplayName("find_similar_products excludes source product and returns same-category items")
    void findSimilarProducts_excludesSourceProduct() {
        AgentTool tool = toolsByName.get("find_similar_products");
        assertThat(tool).isNotNull();

        ProductDto source = new ProductDto();
        source.setProductID("prod-source");
        source.setProductName("Linen Pants");
        source.setProductPrice(500000.0);
        source.setCategory("Bottoms");
        source.setActive(true);

        ProductDto similar1 = new ProductDto();
        similar1.setProductID("prod-other-1");
        similar1.setProductName("Chino Trousers");
        similar1.setProductPrice(480000.0);
        similar1.setCategory("Bottoms");
        similar1.setActive(true);

        ProductDto similar2 = new ProductDto();
        similar2.setProductID("prod-source"); // duplicate to ensure filtered out
        similar2.setProductName("Linen Pants");
        similar2.setProductPrice(500000.0);
        similar2.setCategory("Bottoms");
        similar2.setActive(true);

        when(productService.getProductForViewer("prod-source", customer)).thenReturn(source);
        when(productService.searchProducts("Bottoms")).thenReturn(List.of(similar1, similar2));

        ToolExecutionResult result = tool.execute(Map.of("productId", "prod-source", "maxResults", 5), customer);

        assertThat(result.success()).isTrue();
        List<?> items = (List<?>) result.data();
        assertThat(items).hasSize(1);
    }

    @Test
    @DisplayName("get_order_summary retrieves role-scoped customer orders")
    void getOrderSummary_returnsCustomerOrders() {
        AgentTool tool = toolsByName.get("get_order_summary");
        assertThat(tool).isNotNull();

        OrderHistoryItemDto order = OrderHistoryItemDto.builder()
                .orderNumber("ORD-1001")
                .orderStatus("DELIVERED")
                .totalAmount(new BigDecimal("750000"))
                .build();

        when(orderService.getMyOrders(customer, 10)).thenReturn(List.of(order));

        ToolExecutionResult result = tool.execute(Map.of("limit", 10), customer);

        assertThat(result.success()).isTrue();
        List<?> list = (List<?>) result.data();
        assertThat(list).hasSize(1);
    }
}
