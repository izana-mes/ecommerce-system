package com.example.shop.modules.shipper.service;

import com.example.shop.common.exception.BusinessException;
import com.example.shop.modules.inventory.service.InventoryReservationService;
import com.example.shop.modules.shipper.dto.ShipperDtos;
import com.example.shop.modules.shipper.entity.OrderShipperView;
import com.example.shop.modules.shipper.repository.*;
import com.example.shop.modules.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShipperRealtimeServiceTest {

    @Mock
    private OrderShipperRepository orderShipperRepository;
    @Mock
    private ShipperLocationHistoryRepository locationHistoryRepository;
    @Mock
    private ShipperIssueLogRepository issueLogRepository;
    @Mock
    private ShipperHelpRequestRepository helpRequestRepository;
    @Mock
    private OrderStatusLogRepository orderStatusLogRepository;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private SimpMessagingTemplate messagingTemplate;
    @Mock
    private ObjectMapper objectMapper;
    @Mock
    private InventoryReservationService inventoryReservationService;
    @Mock
    private JdbcTemplate jdbcTemplate;
    @Mock
    private org.springframework.beans.factory.ObjectProvider<com.example.shop.modules.messaging.order.OrderStatusChangedPublisher> orderStatusChangedPublisherProvider;

    @InjectMocks
    private ShipperRealtimeService shipperRealtimeService;

    private User shipperUser;
    private UUID shipperId;

    @BeforeEach
    void setUp() {
        shipperId = UUID.randomUUID();
        shipperUser = User.builder()
                .id(shipperId)
                .email("shipper@example.com")
                .firstName("John")
                .lastName("Delivery")
                .build();
    }

    @Test
    @DisplayName("claimOrder - successfully claims an unassigned order")
    void claimOrder_unassigned_success() {
        OrderShipperView order = new OrderShipperView();
        order.setId(101L);
        order.setOrderNumber("ORD-101");
        order.setOrderStatus("confirmed");
        order.setShippingAddressLine1("123 Main St");
        order.setShippingCity("Hanoi");
        order.setCustomerFirstName("Alice");
        order.setCustomerLastName("Smith");

        when(jdbcTemplate.update(anyString(), any(), any(), any(), any())).thenReturn(1);
        when(orderShipperRepository.findById(101L)).thenReturn(Optional.of(order));

        ShipperDtos.OrderTrackingResponse response = shipperRealtimeService.claimOrder(shipperUser, 101L);

        assertThat(response).isNotNull();
        assertThat(response.getOrderId()).isEqualTo(101L);
        verify(orderStatusLogRepository).save(any());
        verify(messagingTemplate, atLeastOnce()).convertAndSend(anyString(), any(Object.class));
    }

    @Test
    @DisplayName("claimOrder - fails when already assigned to a different shipper or concurrent race")
    void claimOrder_assignedToOther_throwsConflict() {
        when(jdbcTemplate.update(anyString(), any(), any(), any(), any())).thenReturn(0);

        assertThatThrownBy(() -> shipperRealtimeService.claimOrder(shipperUser, 102L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("already been claimed");
    }

    @Test
    @DisplayName("getOrderTracking - IDOR prevented: customer cannot view another customer tracking")
    void getOrderTracking_unauthorizedCustomer_throwsForbidden() {
        User otherCustomer = User.builder().id(UUID.randomUUID()).email("other@example.com").build();
        OrderShipperView order = new OrderShipperView();
        order.setId(301L);
        order.setOrderNumber("ORD-301");
        order.setCustomerEmail("owner@example.com");

        when(orderShipperRepository.findById(301L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> shipperRealtimeService.getOrderTracking(otherCustomer, 301L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Access denied");
    }

    @Test
    @DisplayName("getOrderTracking - owner customer can view tracking")
    void getOrderTracking_ownerCustomer_success() {
        User owner = User.builder().id(UUID.randomUUID()).email("owner@example.com").build();
        OrderShipperView order = new OrderShipperView();
        order.setId(302L);
        order.setOrderNumber("ORD-302");
        order.setCustomerEmail("owner@example.com");
        order.setShippingAddressLine1("789 Pine St");

        when(orderShipperRepository.findById(302L)).thenReturn(Optional.of(order));

        ShipperDtos.OrderTrackingResponse res = shipperRealtimeService.getOrderTracking(owner, 302L);
        assertThat(res).isNotNull();
        assertThat(res.getOrderNumber()).isEqualTo("ORD-302");
    }

    @Test
    @DisplayName("lookupOrder - successfully finds by order number and loads items")
    void lookupOrder_byOrderNumber_success() {
        OrderShipperView order = new OrderShipperView();
        order.setId(205L);
        order.setOrderNumber("ORD-205");
        order.setOrderStatus("processing");
        order.setShipperUserId(shipperId);
        order.setShippingAddressLine1("456 Market St");
        order.setShippingCity("Danang");
        order.setCustomerFirstName("Bob");

        when(orderShipperRepository.findByOrderNumber("ORD-205")).thenReturn(Optional.of(order));

        ShipperDtos.OrderTrackingResponse res = shipperRealtimeService.lookupOrder(shipperUser, "ORD-205");

        assertThat(res).isNotNull();
        assertThat(res.getOrderId()).isEqualTo(205L);
        assertThat(res.getOrderNumber()).isEqualTo("ORD-205");
        assertThat(res.getShippingAddress()).contains("456 Market St", "Danang");
    }

    @Test
    @DisplayName("listAvailableOrders - returns unassigned pending/processing deliveries")
    void listAvailableOrders_returnsList() {
        ShipperOrderListProjection proj = mock(ShipperOrderListProjection.class);
        when(proj.getOrderId()).thenReturn(301L);
        when(proj.getOrderNumber()).thenReturn("ORD-301");
        when(proj.getOrderStatus()).thenReturn("confirmed");
        when(proj.getCustomerFirstName()).thenReturn("Carol");
        when(proj.getShippingAddressLine1()).thenReturn("789 Beach Rd");

        when(orderShipperRepository.listAvailableOrders(50)).thenReturn(List.of(proj));

        List<ShipperDtos.AssignedOrderItem> available = shipperRealtimeService.listAvailableOrders(shipperUser, 50);

        assertThat(available).hasSize(1);
        assertThat(available.get(0).getOrderNumber()).isEqualTo("ORD-301");
        assertThat(available.get(0).getCustomerName()).isEqualTo("Carol");
    }

    @Test
    @DisplayName("updateOrderStatus - DELIVERED marks order completed and sets deliveredAt")
    void updateOrderStatus_delivered() {
        OrderShipperView order = new OrderShipperView();
        order.setId(401L);
        order.setOrderNumber("ORD-401");
        order.setOrderStatus("processing");
        order.setShipperUserId(shipperId);

        when(orderShipperRepository.findById(401L)).thenReturn(Optional.of(order));

        ShipperDtos.StatusUpdateRequest req = new ShipperDtos.StatusUpdateRequest();
        req.setStatus("DELIVERED");
        req.setNote("Delivered to front porch");

        shipperRealtimeService.updateOrderStatus(shipperUser, 401L, req);

        assertThat(order.getOrderStatus()).isEqualTo("completed");
        assertThat(order.getDeliveredAt()).isNotNull();
        assertThat(order.getDeliverySuccess()).isTrue();
        verify(orderShipperRepository).save(order);
    }

    @Test
    @DisplayName("updateOrderStatus - DELIVERED on COD order triggers 'collected' payment status update via JDBC")
    void updateOrderStatus_delivered_cod_setsCollected() {
        OrderShipperView order = new OrderShipperView();
        order.setId(402L);
        order.setOrderNumber("ORD-402");
        order.setOrderStatus("processing");
        order.setPaymentMethod("COD");
        order.setShipperUserId(shipperId);

        when(orderShipperRepository.findById(402L)).thenReturn(Optional.of(order));

        ShipperDtos.StatusUpdateRequest req = new ShipperDtos.StatusUpdateRequest();
        req.setStatus("DELIVERED");
        req.setNote("Left at door");

        shipperRealtimeService.updateOrderStatus(shipperUser, 402L, req);

        assertThat(order.getOrderStatus()).isEqualTo("completed");
        assertThat(order.getDeliverySuccess()).isTrue();
        // COD: jdbcTemplate must be called to update payment_status to 'collected'
        verify(jdbcTemplate, atLeastOnce()).update(
                argThat((String sql) -> sql != null && sql.contains("collected")),
                any(), any()
        );
    }

    @Test
    @DisplayName("updateOrderStatus - DELIVERED on pre-paid (online) order does NOT set payment_status to 'collected'")
    void updateOrderStatus_delivered_online_doesNotSetCollected() {
        OrderShipperView order = new OrderShipperView();
        order.setId(403L);
        order.setOrderNumber("ORD-403");
        order.setOrderStatus("processing");
        order.setPaymentMethod("VNPAY");
        order.setShipperUserId(shipperId);

        when(orderShipperRepository.findById(403L)).thenReturn(Optional.of(order));

        ShipperDtos.StatusUpdateRequest req = new ShipperDtos.StatusUpdateRequest();
        req.setStatus("DELIVERED");
        req.setNote("Signed by customer");

        shipperRealtimeService.updateOrderStatus(shipperUser, 403L, req);

        assertThat(order.getOrderStatus()).isEqualTo("completed");
        // Online-paid: jdbcTemplate must NOT update payment_status to 'paid' (only COD-filtered SQL is used)
        verify(jdbcTemplate, never()).update(
                argThat((String sql) -> sql != null && sql.toLowerCase().contains("payment_status = 'paid'")),
                any(), any()
        );
    }
}
