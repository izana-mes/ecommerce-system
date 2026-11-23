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
public class ShipperOverdueDeliveriesRule implements ProactiveDetectionRule {

    private final JdbcTemplate jdbc;

    @Override public String category() { return "OVERDUE_DELIVERIES"; }
    @Override public String targetRole() { return "SHIPPER"; }

    @Override
    public List<AiProactiveInsight> evaluate() {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE delivery_success IS NULL AND expected_delivery_at IS NOT NULL AND expected_delivery_at < NOW() AND shipper_user_id IS NOT NULL AND order_status NOT IN ('delivered', 'cancelled')",
                Long.class
        );
        if (count == null || count == 0) return List.of();

        String dateKey = LocalDate.now().toString();
        String dedup = "SHIPPER_OVERDUE_" + dateKey;

        AiProactiveInsight insight = AiProactiveInsight.builder()
                .targetRole("SHIPPER")
                .category("OVERDUE_DELIVERIES")
                .title(count + " Assigned Shipments Passed Estimated Delivery Time")
                .summary("There are " + count + " active deliveries past their promised delivery window requiring status updates or customer contact.")
                .evidence("{\"overdueDeliveryCount\":" + count + "}")
                .suggestedAction("Update customer delivery time, report route issues, or expedite drop-off.")
                .suggestedGoal("Inspect assigned delivery orders and update delivery status for overdue shipments")
                .status(InsightStatus.ACTIVE)
                .dedupKey(dedup)
                .priority("HIGH")
                .build();

        return List.of(insight);
    }
}
