package com.example.shop.modules.ai.agent.proactive.rules;

import com.example.shop.modules.ai.agent.entity.AiProactiveInsight;
import com.example.shop.modules.ai.agent.entity.InsightStatus;
import com.example.shop.modules.ai.agent.proactive.ProactiveDetectionRule;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

@Component
@RequiredArgsConstructor
public class SellerDelayedOrdersRule implements ProactiveDetectionRule {

    private final JdbcTemplate jdbc;

    @Override public String category() { return "DELAYED_FULFILLMENT"; }
    @Override public String targetRole() { return "SELLER"; }

    @Override
    public List<AiProactiveInsight> evaluate() {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE order_status = 'processing' AND created_at < NOW() - INTERVAL '24 hours'",
                Long.class
        );
        if (count == null || count == 0) return List.of();

        String dateKey = LocalDate.now().toString();
        String dedup = "SELLER_DELAYED_ORDERS_" + dateKey;

        AiProactiveInsight insight = AiProactiveInsight.builder()
                .targetRole("SELLER")
                .category("DELAYED_FULFILLMENT")
                .title(count + " Orders In Processing For Over 24 Hours")
                .summary("There are " + count + " customer orders awaiting warehouse packaging or shipper handover exceeding the 24-hour SLA.")
                .evidence("{\"delayedProcessingCount\":" + count + "}")
                .suggestedAction("Inspect unfulfilled orders and update shipment status to avoid cancellation penalties.")
                .suggestedGoal("Review unfulfilled seller orders and expedite package handover")
                .status(InsightStatus.ACTIVE)
                .dedupKey(dedup)
                .priority("HIGH")
                .build();

        return List.of(insight);
    }
}
