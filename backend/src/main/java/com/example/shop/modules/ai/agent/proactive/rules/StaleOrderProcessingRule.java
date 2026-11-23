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
public class StaleOrderProcessingRule implements ProactiveDetectionRule {

    private final JdbcTemplate jdbc;

    @Override public String category() { return "STALE_ORDERS"; }
    @Override public String targetRole() { return "ADMIN"; }

    @Override
    public List<AiProactiveInsight> evaluate() {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM orders WHERE status = 'PENDING' AND created_at < NOW() - INTERVAL '2 hours'",
                Long.class
        );
        if (count == null || count == 0) return List.of();

        String dateKey = LocalDate.now().toString();
        String dedup = "STALE_ORDERS_" + dateKey;

        AiProactiveInsight insight = AiProactiveInsight.builder()
                .targetRole("ADMIN")
                .category("STALE_ORDERS")
                .title(count + " Orders In PENDING Status Exceeding 2 Hours")
                .summary("There are currently " + count + " customer orders remaining unconfirmed or unassigned for more than 2 hours.")
                .evidence("{\"stalePendingCount\":" + count + "}")
                .suggestedAction("Investigate payment gateways and seller fulfillment queues to expedite orders.")
                .suggestedGoal("Review and unblock stale pending customer orders")
                .status(InsightStatus.ACTIVE)
                .dedupKey(dedup)
                .priority("HIGH")
                .build();

        return List.of(insight);
    }
}
