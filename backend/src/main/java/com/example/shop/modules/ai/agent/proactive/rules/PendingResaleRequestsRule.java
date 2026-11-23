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
public class PendingResaleRequestsRule implements ProactiveDetectionRule {

    private final JdbcTemplate jdbc;

    @Override public String category() { return "PARTNERSHIP_REQUEST"; }
    @Override public String targetRole() { return "SUPPLIER"; }

    @Override
    public List<AiProactiveInsight> evaluate() {
        Long count = jdbc.queryForObject("SELECT count(*) FROM seller_resale_requests WHERE status = 'PENDING'", Long.class);
        if (count == null || count == 0) return List.of();

        String dateKey = LocalDate.now().toString();
        String dedup = "SUPPLIER_RESALE_PENDING_" + dateKey;

        AiProactiveInsight insight = AiProactiveInsight.builder()
                .targetRole("SUPPLIER")
                .category("PARTNERSHIP_REQUEST")
                .title(count + " New Seller Resale Partnership Requests")
                .summary("There are " + count + " pending resale requests from verified sellers interested in stocking your wholesale items.")
                .evidence("{\"pendingResaleCount\":" + count + "}")
                .suggestedAction("Inspect seller commercial proposals and allocate initial resale stock.")
                .suggestedGoal("Review incoming seller partnership requests and allocate stock")
                .status(InsightStatus.ACTIVE)
                .dedupKey(dedup)
                .priority("MEDIUM")
                .build();

        return List.of(insight);
    }
}
