package com.example.shop.modules.ai.agent.proactive.rules;

import com.example.shop.modules.ai.agent.entity.AiProactiveInsight;
import com.example.shop.modules.ai.agent.entity.InsightStatus;
import com.example.shop.modules.ai.agent.proactive.ProactiveDetectionRule;
import com.example.shop.modules.productapproval.entity.ProductChangeRequestStatus;
import com.example.shop.modules.productapproval.repository.ProductChangeRequestRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

@Component
@RequiredArgsConstructor
public class PendingModerationRule implements ProactiveDetectionRule {

    private final ProductChangeRequestRepository changeRequestRepo;

    @Override public String category() { return "MODERATION_BACKLOG"; }
    @Override public String targetRole() { return "ADMIN"; }

    @Override
    public List<AiProactiveInsight> evaluate() {
        long count = changeRequestRepo.countByStatus(ProductChangeRequestStatus.PENDING);
        if (count == 0) return List.of();

        String dateKey = LocalDate.now().toString();
        String dedup = "MODERATION_BACKLOG_" + dateKey;

        AiProactiveInsight insight = AiProactiveInsight.builder()
                .targetRole("ADMIN")
                .category("MODERATION_BACKLOG")
                .title(count + " Product Moderation Requests Pending Review")
                .summary("Sellers have submitted " + count + " product updates or creations waiting for admin review.")
                .evidence("{\"pendingModerationCount\":" + count + "}")
                .suggestedAction("Review and approve or reject pending product change requests.")
                .suggestedGoal("Review pending product moderation requests and approve qualified items")
                .status(InsightStatus.ACTIVE)
                .dedupKey(dedup)
                .priority("HIGH")
                .build();

        return List.of(insight);
    }
}
