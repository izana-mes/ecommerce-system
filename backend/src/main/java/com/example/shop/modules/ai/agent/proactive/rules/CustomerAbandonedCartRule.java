package com.example.shop.modules.ai.agent.proactive.rules;

import com.example.shop.modules.ai.agent.entity.AiProactiveInsight;
import com.example.shop.modules.ai.agent.entity.InsightStatus;
import com.example.shop.modules.ai.agent.proactive.ProactiveDetectionRule;
import com.example.shop.modules.cart.repository.AbandonedCartCandidateProjection;
import com.example.shop.modules.cart.repository.CartItemRepository;
import com.example.shop.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class CustomerAbandonedCartRule implements ProactiveDetectionRule {

    private final CartItemRepository cartItemRepository;

    @Override public String category() { return "ABANDONED_CART"; }
    @Override public String targetRole() { return "CUSTOMER"; }

    @Override
    public List<AiProactiveInsight> evaluate() {
        // Cutoff: items inactive for at least 1 hour
        LocalDateTime cutoff = LocalDateTime.now().minusHours(1);
        List<AbandonedCartCandidateProjection> candidates = cartItemRepository.findAbandonedCartCandidates(cutoff);
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }

        List<AiProactiveInsight> insights = new ArrayList<>();
        String dateKey = LocalDate.now().toString();

        for (AbandonedCartCandidateProjection candidate : candidates) {
            if (candidate.getUserId() == null) continue;

            User targetUser = new User();
            targetUser.setId(candidate.getUserId());

            String dedup = "ABANDONED_CART_" + candidate.getUserId() + "_" + dateKey;
            AiProactiveInsight insight = AiProactiveInsight.builder()
                    .targetRole("CUSTOMER")
                    .targetUser(targetUser)
                    .category("ABANDONED_CART")
                    .title("Unfinished Checkout: " + candidate.getItemCount() + " items in your bag")
                    .summary("You have " + candidate.getTotalQuantity() + " items saved in your cart. AI can verify current stock availability and prepare your checkout calculation.")
                    .evidence("{\"itemCount\":" + candidate.getItemCount() + ",\"totalQty\":" + candidate.getTotalQuantity() + "}")
                    .suggestedAction("Inspect cart health and calculate taxes, shipping, and total.")
                    .suggestedGoal("Inspect my cart items, verify stock availability, and prepare my checkout summary")
                    .status(InsightStatus.ACTIVE)
                    .dedupKey(dedup)
                    .priority("MEDIUM")
                    .build();

            insights.add(insight);
        }

        return insights;
    }
}
