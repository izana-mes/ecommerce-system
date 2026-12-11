package com.example.shop.modules.messaging.order;

import com.example.shop.common.mail.EmailService;
import com.example.shop.common.mail.EmailTemplateService;
import com.example.shop.config.ConditionalOnRabbitEnabled;
import com.example.shop.modules.notification.service.CustomerNotificationService;
import com.example.shop.modules.order.service.FulfillmentNotificationService;
import com.example.shop.modules.seller.finance.service.SellerFinanceService;
import com.example.shop.modules.supplier.finance.service.SupplierFinanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Component
@RequiredArgsConstructor
@ConditionalOnRabbitEnabled
@Slf4j
public class OrderStatusChangedConsumer {

    private final EmailService emailService;
    private final EmailTemplateService emailTemplateService;
    private final FulfillmentNotificationService fulfillmentNotificationService;
    private final CustomerNotificationService customerNotificationService;
    private final ObjectProvider<StringRedisTemplate> redisTemplateProvider;
    private final ObjectProvider<JdbcTemplate> jdbcTemplateProvider;
    private final ObjectProvider<SellerFinanceService> sellerFinanceServiceProvider;
    private final ObjectProvider<SupplierFinanceService> supplierFinanceServiceProvider;

    private static final Duration DEDUP_TTL = Duration.ofHours(24);

    @Value("${application.bootstrap.admin.email}")
    private String adminEmail;

    private static final Map<String, String> STATUS_LABELS = Map.of(
            "processing", "Being Processed",
            "shipped", "Shipped",
            "completed", "Delivered",
            "cancelled", "Cancelled",
            "paid", "Payment Confirmed"
    );

    private static final Map<String, String> STATUS_COLORS = Map.of(
            "processing", "#f59e0b",
            "shipped", "#3b82f6",
            "completed", "#10b981",
            "cancelled", "#ef4444",
            "paid", "#10b981"
    );

    @RabbitListener(queues = "${application.messaging.queue.order-status-changed}")
    public void consume(OrderStatusChangedEvent event) {
        if (event == null || event.getCustomerEmail() == null || event.getCustomerEmail().isBlank()) {
            log.warn("Received null/incomplete order status changed event");
            return;
        }

        StringRedisTemplate redis = redisTemplateProvider.getIfAvailable();
        if (redis != null) {
            String dedupKey = "msg:idemp:order-status:" + safe(event.getOrderNumber()) + ":"
                    + safe(event.getOldStatus()).toLowerCase() + ":"
                    + safe(event.getNewStatus()).toLowerCase() + ":"
                    + safe(event.getNewPaymentStatus()).toLowerCase();
            try {
                Boolean isNew = redis.opsForValue().setIfAbsent(dedupKey, "1", DEDUP_TTL);
                if (Boolean.FALSE.equals(isNew)) {
                    log.info("Duplicate order status changed event skipped for order {} ({} -> {})",
                            event.getOrderNumber(), event.getOldStatus(), event.getNewStatus());
                    return;
                }
            } catch (Exception ex) {
                log.warn("Redis dedup check failed for order status changed {}, processing anyway: {}",
                        event.getOrderNumber(), ex.getMessage());
            }
        }


        String newStatus = safe(event.getNewStatus()).toLowerCase();
        String newPaymentStatus = safe(event.getNewPaymentStatus()).toLowerCase();
        if (!newStatus.isBlank() && !newStatus.equals(safe(event.getOldStatus()).toLowerCase())) {
            customerNotificationService.createForEmail(event.getCustomerEmail(), "order-status:" + safe(event.getOrderNumber()) + ":" + newStatus,
                    "order", "Order " + safe(event.getOrderNumber()) + " updated",
                    "Your order status is now " + capitalize(newStatus) + ".", "/orders");
        }
        if ("paid".equals(newPaymentStatus) && !"paid".equals(safe(event.getOldPaymentStatus()).toLowerCase())) {
            customerNotificationService.createForEmail(event.getCustomerEmail(), "payment-paid:" + safe(event.getOrderNumber()),
                    "payment", "Payment confirmed", "Payment for order " + safe(event.getOrderNumber()) + " was successful.", "/orders");
            settleOrderIncome(event.getOrderNumber());
        } else if ("paid".equals(newStatus) && !"paid".equals(safe(event.getOldStatus()).toLowerCase())) {
            settleOrderIncome(event.getOrderNumber());
        } else if ("refunded".equals(newPaymentStatus) && !"refunded".equals(safe(event.getOldPaymentStatus()).toLowerCase())) {
            settleOrderRefund(event.getOrderNumber());
        } else if ("cancelled".equals(newStatus) && "paid".equalsIgnoreCase(safe(event.getOldPaymentStatus()))) {
            settleOrderRefund(event.getOrderNumber());
        } else if ("failed".equals(newPaymentStatus) && !"failed".equals(safe(event.getOldPaymentStatus()).toLowerCase())) {
            customerNotificationService.createForEmail(event.getCustomerEmail(), "payment-failed:" + safe(event.getOrderNumber()),
                    "payment", "Payment failed", "Payment for order " + safe(event.getOrderNumber()) + " could not be completed.", "/orders");
            try {
                String customerName = safe(event.getCustomerName()).isBlank() ? "Customer" : event.getCustomerName();
                String failEmail = emailTemplateService.generatePaymentResultEmail(
                        customerName,
                        event.getOrderNumber(),
                        false,
                        null,
                        null,
                        "Online payment",
                        "The payment transaction was cancelled or declined by the provider."
                );
                emailService.sendEmail(event.getCustomerEmail(), "Payment Failed - Order " + safe(event.getOrderNumber()), failEmail);
            } catch (Exception ex) {
                log.warn("Failed to send payment failure email for order {}: {}", event.getOrderNumber(), ex.getMessage());
            }
        }
        String label = STATUS_LABELS.getOrDefault(newStatus, capitalize(newStatus));
        String color = STATUS_COLORS.getOrDefault(newStatus, "#6b7280");

        String subject = "Order Update - " + safe(event.getOrderNumber()) + " is now " + label;

        String content = """
                <html>
                  <body style="font-family:Arial,sans-serif;color:#111;max-width:600px;margin:0 auto;">
                    <div style="background:linear-gradient(135deg,#1e3a5f,#2563eb);padding:24px;border-radius:12px 12px 0 0;">
                      <h2 style="color:#fff;margin:0;">Order Status Update</h2>
                    </div>
                    <div style="padding:24px;border:1px solid #e5e7eb;border-top:none;border-radius:0 0 12px 12px;">
                      <p>Hi %s,</p>
                      <p>Your order <strong>%s</strong> has been updated:</p>
                      <div style="text-align:center;margin:24px 0;">
                        <span style="display:inline-block;background:%s;color:#fff;padding:12px 32px;border-radius:8px;font-size:18px;font-weight:bold;">
                          %s
                        </span>
                      </div>
                      %s
                      <hr style="border:none;border-top:1px solid #e5e7eb;margin:20px 0;"/>
                      <p style="color:#6b7280;font-size:12px;">If you have any questions about your order, please contact our support team.</p>
                    </div>
                  </body>
                </html>
                """.formatted(
                esc(safe(event.getCustomerName()).isBlank() ? "Customer" : event.getCustomerName()),
                esc(event.getOrderNumber()),
                color,
                esc(label),
                getStatusMessage(newStatus)
        );

        emailService.sendEmail(event.getCustomerEmail(), subject, content);
        log.info("Order status change email sent to {} for order {}", event.getCustomerEmail(), event.getOrderNumber());

        String oldPayment = safe(event.getOldPaymentStatus()).toLowerCase();
        String newPayment = safe(event.getNewPaymentStatus()).toLowerCase();
        String oldStatus = safe(event.getOldStatus()).toLowerCase();
        boolean turnedPaid = ("paid".equals(newPayment) && !"paid".equals(oldPayment))
                || ("paid".equals(newStatus) && !"paid".equals(oldStatus));
        if (turnedPaid) {
            fulfillmentNotificationService.notifyShippersOrderPaid(
                    event.getOrderId(),
                    event.getOrderNumber(),
                    event.getCustomerEmail()
            );
        }

        // Send notification to admin if order is shipped
        if ("shipped".equals(newStatus) && StringUtils.hasText(adminEmail)) {
            String adminSubject = "Order Shipped - " + safe(event.getOrderNumber());
            String adminContent = """
                    <html>
                      <body style="font-family:Arial,sans-serif;color:#111;max-width:600px;margin:0 auto;">
                        <div style="background:linear-gradient(135deg,#1e3a5f,#2563eb);padding:24px;border-radius:12px 12px 0 0;">
                          <h2 style="color:#fff;margin:0;">Order Shipped Notification</h2>
                        </div>
                        <div style="padding:24px;border:1px solid #e5e7eb;border-top:none;border-radius:0 0 12px 12px;">
                          <p>Order <strong>%s</strong> has been shipped.</p>
                          <p>Customer: %s (%s)</p>
                          <p>Please monitor the delivery status.</p>
                        </div>
                      </body>
                    </html>
                    """.formatted(
                    esc(event.getOrderNumber()),
                    esc(safe(event.getCustomerName())),
                    esc(event.getCustomerEmail())
            );
            emailService.sendEmail(adminEmail, adminSubject, adminContent);
            log.info("Order shipped notification sent to admin for order {}", event.getOrderNumber());
        }
    }

    private String getStatusMessage(String status) {
        return switch (status) {
            case "shipped" -> "<p>🚚 Your order is on its way! You will receive a delivery notification soon.</p>";
            case "completed" -> "<p>✅ Your order has been delivered. We hope you enjoy your purchase!</p>";
            case "cancelled" -> "<p>❌ Your order has been cancelled. If you did not request this, please contact support.</p>";
            case "processing" -> "<p>⚙️ We're preparing your order. It will be shipped soon.</p>";
            case "paid" -> "<p>💳 Your payment has been confirmed. We'll start processing your order shortly.</p>";
            default -> "<p>Your order status has been updated.</p>";
        };
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private String capitalize(String value) {
        String s = safe(value);
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase() + s.substring(1);
    }

    private String esc(String value) {
        return safe(value)
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private void settleOrderIncome(String orderNumber) {
        if (!StringUtils.hasText(orderNumber)) return;
        JdbcTemplate jdbc = jdbcTemplateProvider.getIfAvailable();
        SellerFinanceService sellerFinance = sellerFinanceServiceProvider.getIfAvailable();
        SupplierFinanceService supplierFinance = supplierFinanceServiceProvider.getIfAvailable();
        if (jdbc == null) return;

        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    """
                    SELECT
                        oi.product_id,
                        COALESCE(oi.seller_user_id, p.seller_user_id) AS seller_user_id,
                        COALESCE(oi.supplier_user_id, p.supplier_user_id) AS supplier_user_id,
                        oi.line_total,
                        COALESCE(oi.supplier_line_total, oi.line_total) AS supplier_line_total
                    FROM order_items oi
                    INNER JOIN orders o ON o.id = oi.order_id
                    LEFT JOIN products p ON p.product_id = oi.product_id
                    WHERE o.order_number = ?
                    """,
                    orderNumber
            );

            for (Map<String, Object> row : rows) {
                String productId = Objects.toString(row.get("product_id"), "");
                UUID sellerId = row.get("seller_user_id") != null ? (UUID) row.get("seller_user_id") : null;
                UUID supplierId = row.get("supplier_user_id") != null ? (UUID) row.get("supplier_user_id") : null;
                java.math.BigDecimal lineTotal = (java.math.BigDecimal) row.get("line_total");
                java.math.BigDecimal supplierLineTotal = (java.math.BigDecimal) row.get("supplier_line_total");

                if (sellerFinance != null && sellerId != null && lineTotal != null && lineTotal.compareTo(java.math.BigDecimal.ZERO) > 0) {
                    try {
                        sellerFinance.recordOrderIncome(sellerId, orderNumber, productId, lineTotal);
                    } catch (Exception ex) {
                        log.warn("Failed to settle seller income for order {} seller {}: {}", orderNumber, sellerId, ex.getMessage());
                    }
                }

                if (supplierFinance != null && supplierId != null && supplierLineTotal != null && supplierLineTotal.compareTo(java.math.BigDecimal.ZERO) > 0) {
                    try {
                        supplierFinance.recordOrderIncome(supplierId, orderNumber, productId, supplierLineTotal);
                    } catch (Exception ex) {
                        log.warn("Failed to settle supplier income for order {} supplier {}: {}", orderNumber, supplierId, ex.getMessage());
                    }
                }
            }
        } catch (Exception ex) {
            log.error("Failed to query order items for income settlement on order {}: {}", orderNumber, ex.getMessage());
        }
    }

    private void settleOrderRefund(String orderNumber) {
        if (!StringUtils.hasText(orderNumber)) return;
        JdbcTemplate jdbc = jdbcTemplateProvider.getIfAvailable();
        SellerFinanceService sellerFinance = sellerFinanceServiceProvider.getIfAvailable();
        SupplierFinanceService supplierFinance = supplierFinanceServiceProvider.getIfAvailable();
        if (jdbc == null) return;

        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    """
                    SELECT
                        COALESCE(oi.seller_user_id, p.seller_user_id) AS seller_user_id,
                        COALESCE(oi.supplier_user_id, p.supplier_user_id) AS supplier_user_id,
                        SUM(oi.line_total) AS seller_total,
                        SUM(COALESCE(oi.supplier_line_total, oi.line_total)) AS supplier_total
                    FROM order_items oi
                    INNER JOIN orders o ON o.id = oi.order_id
                    LEFT JOIN products p ON p.product_id = oi.product_id
                    WHERE o.order_number = ?
                    GROUP BY COALESCE(oi.seller_user_id, p.seller_user_id), COALESCE(oi.supplier_user_id, p.supplier_user_id)
                    """,
                    orderNumber
            );

            for (Map<String, Object> row : rows) {
                UUID sellerId = row.get("seller_user_id") != null ? (UUID) row.get("seller_user_id") : null;
                UUID supplierId = row.get("supplier_user_id") != null ? (UUID) row.get("supplier_user_id") : null;
                java.math.BigDecimal sellerTotal = (java.math.BigDecimal) row.get("seller_total");
                java.math.BigDecimal supplierTotal = (java.math.BigDecimal) row.get("supplier_total");

                if (sellerFinance != null && sellerId != null && sellerTotal != null && sellerTotal.compareTo(java.math.BigDecimal.ZERO) > 0) {
                    try {
                        sellerFinance.recordRefund(sellerId, orderNumber, sellerTotal);
                    } catch (Exception ex) {
                        log.warn("Failed to record seller refund for order {}: {}", orderNumber, ex.getMessage());
                    }
                }

                if (supplierFinance != null && supplierId != null && supplierTotal != null && supplierTotal.compareTo(java.math.BigDecimal.ZERO) > 0) {
                    try {
                        supplierFinance.recordRefund(supplierId, orderNumber, supplierTotal);
                    } catch (Exception ex) {
                        log.warn("Failed to record supplier refund for order {}: {}", orderNumber, ex.getMessage());
                    }
                }
            }
        } catch (Exception ex) {
            log.error("Failed to query order items for refund processing on order {}: {}", orderNumber, ex.getMessage());
        }
    }
}
