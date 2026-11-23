package com.example.shop.modules.ai.agent;

import com.example.shop.modules.admin.service.AdminDashboardService;
import com.example.shop.modules.ai.agent.tool.DynamicAgentToolRegistry;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.impl.*;
import com.example.shop.modules.cart.service.CartService;
import com.example.shop.modules.order.service.OrderService;
import com.example.shop.modules.product.dto.ProductDto;
import com.example.shop.modules.product.service.ProductService;
import com.example.shop.modules.productapproval.repository.ProductChangeRequestRepository;
import com.example.shop.modules.productapproval.service.ProductChangeRequestService;
import com.example.shop.modules.resale.repository.SellerProductAllocationRepository;
import com.example.shop.modules.resale.repository.SupplierProductRepository;
import com.example.shop.modules.resale.service.ResaleService;
import com.example.shop.modules.review.service.ProductReviewService;
import com.example.shop.modules.seller.finance.dto.SellerBalanceDto;
import com.example.shop.modules.seller.finance.service.SellerFinanceService;
import com.example.shop.modules.supplier.finance.dto.SupplierBalanceDto;
import com.example.shop.modules.supplier.finance.service.SupplierFinanceService;
import com.example.shop.modules.role.entity.Role;
import com.example.shop.modules.seller.catalog.service.SellerCatalogService;
import com.example.shop.modules.seller.dashboard.service.SellerDashboardService;
import com.example.shop.modules.seller.order.service.SellerOrderService;
import com.example.shop.modules.shipper.service.ShipperRealtimeService;
import com.example.shop.modules.supplier.dashboard.service.SupplierDashboardService;
import com.example.shop.modules.user.entity.User;
import com.example.shop.modules.wishlist.service.WishlistService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DynamicAgentToolRegistryTest {

    @Mock ProductService productService;
    @Mock CartService cartService;
    @Mock WishlistService wishlistService;
    @Mock OrderService orderService;
    @Mock ProductReviewService reviewService;

    @Mock SellerDashboardService sellerDashboard;
    @Mock SellerOrderService sellerOrders;
    @Mock SellerCatalogService sellerCatalog;
    @Mock ResaleService resaleService;
    @Mock SellerProductAllocationRepository allocationRepo;
    @Mock ProductChangeRequestService changeRequestService;
    @Mock SellerFinanceService sellerFinanceService;

    @Mock SupplierDashboardService supplierDashboard;
    @Mock SupplierProductRepository supplierProducts;
    @Mock SupplierFinanceService supplierFinanceService;

    @Mock ShipperRealtimeService shipperService;

    @Mock AdminDashboardService adminDashboard;
    @Mock ProductChangeRequestRepository changeRequestRepo;

    private DynamicAgentToolRegistry registry;

    @BeforeEach
    void setUp() {
        CustomerShoppingTools customerTools = new CustomerShoppingTools(productService, cartService, wishlistService, orderService, reviewService);
        SellerManagementTools sellerTools = new SellerManagementTools(sellerDashboard, sellerOrders, sellerCatalog, resaleService, allocationRepo, changeRequestService, sellerFinanceService);
        SupplierManagementTools supplierTools = new SupplierManagementTools(supplierDashboard, resaleService, supplierProducts, supplierFinanceService);
        ShipperManagementTools shipperTools = new ShipperManagementTools(shipperService);
        AdminManagementTools adminTools = new AdminManagementTools(adminDashboard, changeRequestRepo, changeRequestService, productService);

        registry = new DynamicAgentToolRegistry(customerTools, sellerTools, supplierTools, shipperTools, adminTools);
        registry.init();
    }

    @Test
    @DisplayName("Customer can execute public and shopping tools")
    void customerCanExecuteCustomerTools() {
        User customer = userWithRole("USER");
        ProductDto p = new ProductDto();
        p.setProductID("prod-1");
        p.setProductName("Summer Floral Dress");
        p.setActive(true);
        p.setProductPrice(350000.0);
        when(productService.searchProducts("dress")).thenReturn(List.of(p));

        ToolExecutionResult result = registry.execute("search_products", Map.of("query", "dress"), customer);
        assertThat(result.success()).isTrue();
        assertThat(result.products()).hasSize(1);
    }

    @Test
    @DisplayName("Customer is denied access to seller management tools")
    void customerCannotExecuteSellerTools() {
        User customer = userWithRole("USER");

        assertThatThrownBy(() -> registry.execute("get_seller_overview", Map.of(), customer))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("not authorized");
    }

    @Test
    @DisplayName("Customer is denied access to admin tools")
    void customerCannotExecuteAdminTools() {
        User customer = userWithRole("USER");

        assertThatThrownBy(() -> registry.execute("get_platform_metrics", Map.of(), customer))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("not authorized");
    }

    @Test
    @DisplayName("Seller is denied access to admin moderation queue")
    void sellerCannotExecuteAdminTools() {
        User seller = userWithRole("SELLER");

        assertThatThrownBy(() -> registry.execute("get_moderation_queue", Map.of(), seller))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("not authorized");
    }

    @Test
    @DisplayName("Unauthenticated user cannot execute authenticated customer cart tools")
    void unauthenticatedUserCannotAccessCart() {
        assertThatThrownBy(() -> registry.execute("get_my_cart", Map.of(), null))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Sign in is required");
    }

    @Test
    @DisplayName("Shipper can execute list_available_orders")
    void shipperCanListAvailableOrders() {
        User shipper = userWithRole("SHIPPER");
        when(shipperService.listAvailableOrders(shipper, 20)).thenReturn(List.of());

        ToolExecutionResult result = registry.execute("list_available_orders", Map.of(), shipper);
        assertThat(result.success()).isTrue();
    }

    @Test
    @DisplayName("Seller can execute get_seller_finance")
    void sellerCanExecuteFinanceTool() {
        User seller = userWithRole("SELLER");
        SellerBalanceDto balance = SellerBalanceDto.builder().build();
        when(sellerFinanceService.getBalance(seller.getId())).thenReturn(balance);
        when(sellerFinanceService.getTransactions(seller.getId(), 0, 10)).thenReturn(null);

        ToolExecutionResult result = registry.execute("get_seller_finance", Map.of(), seller);
        assertThat(result.success()).isTrue();
    }

    @Test
    @DisplayName("Supplier can execute get_supplier_finance")
    void supplierCanExecuteFinanceTool() {
        User supplier = userWithRole("SUPPLIER");
        SupplierBalanceDto balance = SupplierBalanceDto.builder().build();
        when(supplierFinanceService.getBalance(supplier.getId())).thenReturn(balance);
        when(supplierFinanceService.getTransactions(supplier.getId(), 0, 10)).thenReturn(null);

        ToolExecutionResult result = registry.execute("get_supplier_finance", Map.of(), supplier);
        assertThat(result.success()).isTrue();
    }

    @Test
    @DisplayName("Executing tool with missing required parameters fails schema validation")
    void missingRequiredParameterFailsValidation() {
        User customer = userWithRole("USER");
        ToolExecutionResult result = registry.execute("get_product_details", Map.of(), customer);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("required parameter 'productId' is missing");
    }

    @Test
    @DisplayName("Executing tool with unresolved placeholder fails schema validation")
    void unresolvedPlaceholderFailsValidation() {
        User customer = userWithRole("USER");
        ToolExecutionResult result = registry.execute("get_product_details", Map.of("productId", "{{step1[0].productID}}"), customer);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("contains unresolved placeholder");
    }

    @Test
    @DisplayName("Executing tool with invalid number type fails schema validation")
    void invalidNumberTypeFailsValidation() {
        User seller = userWithRole("SELLER");
        // create_resale_request requires supplierProductId (string) and proposedRetailPrice (number)
        ToolExecutionResult result = registry.execute("create_resale_request", Map.of("supplierProductId", "sp-101", "proposedRetailPrice", "not-a-number"), seller);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("must be a valid number");
    }

    @Test
    @DisplayName("Executing tool with null byte injection is rejected")
    void nullByteInjectionIsRejected() {
        User customer = userWithRole("USER");
        ToolExecutionResult result = registry.execute("search_products", Map.of("query", "jeans\0malicious"), customer);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("null byte detected");
    }

    private User userWithRole(String roleName) {
        Role role = new Role();
        role.setName("ROLE_" + roleName);
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail(roleName.toLowerCase() + "@shop.local");
        user.setRoles(List.of(role));
        return user;
    }
}
