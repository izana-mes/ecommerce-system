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
public class ShipperDeliveriesRule implements ProactiveDetectionRule {

    private final JdbcTemplate jdbc;

    @Override public String category() { return "DELIVERY_WORKLOAD"; }
    @Override public String targetRole() { return "SHIPPER"; }

    @Override
    public List<AiProactiveInsight> evaluate() {
        Long openIssues = jdbc.queryForObject("SELECT count(*) FROM shipper_issue_logs WHERE status = 'OPEN'", Long.class);
        if (openIssues == null || openIssues == 0) return List.of();

        String dateKey = LocalDate.now().toString();
        String dedup = "SHIPPER_ISSUES_" + dateKey;

        AiProactiveInsight insight = AiProactiveInsight.builder()
                .targetRole("SHIPPER")
                .category("DELIVERY_WORKLOAD")
                .title(openIssues + " Open Delivery Exceptions Requiring Resolution")
                .summary("There are currently " + openIssues + " unresolved delivery exception logs recorded on active shipments.")
                .evidence("{\"openIssueCount\":" + openIssues + "}")
                .suggestedAction("Review shipment exceptions and adjust delivery timelines or contact customers.")
                .suggestedGoal("Inspect assigned delivery orders and resolve open delivery exceptions")
                .status(InsightStatus.ACTIVE)
                .dedupKey(dedup)
                .priority("HIGH")
                .build();

        return List.of(insight);
    }
}
