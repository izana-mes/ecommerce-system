package com.example.shop.modules.ai.agent.proactive;

import com.example.shop.modules.ai.agent.entity.AiProactiveInsight;

import java.util.List;

public interface ProactiveDetectionRule {
    String category();
    String targetRole();
    List<AiProactiveInsight> evaluate();
}
