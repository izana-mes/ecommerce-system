package com.example.shop.modules.ai.agent.proactive.rules;

import com.example.shop.modules.ai.agent.entity.AiProactiveInsight;
import com.example.shop.modules.ai.agent.entity.InsightStatus;
import com.example.shop.modules.ai.agent.proactive.ProactiveDetectionRule;
import com.example.shop.modules.product.service.ProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.*;

@Component
@RequiredArgsConstructor
public class LowStockDetectionRule implements ProactiveDetectionRule {

    private final ProductService productService;

    @Override public String category() { return "LOW_STOCK"; }
    @Override public String targetRole() { return "ADMIN"; }

    @Override
    public List<AiProactiveInsight> evaluate() {
        var health = productService.getInventoryHealth(5);
        Object lowObj = health.get("lowStockItems");
        if (!(lowObj instanceof List<?> list) || list.isEmpty()) return List.of();

        int count = list.size();
        String dateKey = LocalDate.now().toString();
        String dedup = "LOW_STOCK_PLATFORM_" + dateKey;

        AiProactiveInsight insight = AiProactiveInsight.builder()
                .targetRole("ADMIN")
                .category("LOW_STOCK")
                .title(count + " Products Reached Low Stock Threshold")
                .summary("Platform inventory check detected " + count + " items with inventory <= 5 units.")
                .evidence("{\"lowStockCount\":" + count + "}")
                .suggestedAction("Inspect low inventory products and alert sellers to restock.")
                .suggestedGoal("Review low stock products and notify sellers for replenishment")
                .status(InsightStatus.ACTIVE)
                .dedupKey(dedup)
                .priority("HIGH")
                .build();

        return List.of(insight);
    }
}
