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
public class SellerLowAllocationRule implements ProactiveDetectionRule {

    private final JdbcTemplate jdbc;

    @Override public String category() { return "DEPLETED_ALLOCATION"; }
    @Override public String targetRole() { return "SELLER"; }

    @Override
    public List<AiProactiveInsight> evaluate() {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM seller_product_allocations WHERE status = 'ACTIVE' AND (allocated_quantity - sold_quantity) <= 5",
                Long.class
        );
        if (count == null || count == 0) return List.of();

        String dateKey = LocalDate.now().toString();
        String dedup = "SELLER_LOW_ALLOCATION_" + dateKey;

        AiProactiveInsight insight = AiProactiveInsight.builder()
                .targetRole("SELLER")
                .category("DEPLETED_ALLOCATION")
                .title(count + " Resale Listings Running Critically Low On Stock")
                .summary("You have " + count + " active supplier resale allocations with 5 or fewer remaining units.")
                .evidence("{\"lowAllocationCount\":" + count + "}")
                .suggestedAction("Request additional stock allocation from suppliers or replenish inventory.")
                .suggestedGoal("Search supplier offers and request stock replenishment for low-inventory resale listings")
                .status(InsightStatus.ACTIVE)
                .dedupKey(dedup)
                .priority("HIGH")
                .build();

        return List.of(insight);
    }
}
