package com.example.shop.modules.ai.agent.proactive;

import com.example.shop.modules.ai.agent.dto.CreateTaskRequest;
import com.example.shop.modules.ai.agent.dto.TaskDetailDto;
import com.example.shop.modules.ai.agent.entity.AiProactiveInsight;
import com.example.shop.modules.ai.agent.entity.InsightStatus;
import com.example.shop.modules.ai.agent.orchestrator.AgentTaskService;
import com.example.shop.modules.ai.agent.proactive.dto.ProactiveInsightDto;
import com.example.shop.modules.ai.agent.repository.AiProactiveInsightRepository;
import com.example.shop.modules.ai.agent.tool.DynamicAgentToolRegistry;
import com.example.shop.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProactiveIntelligenceService {

    private final List<ProactiveDetectionRule> rules;
    private final AiProactiveInsightRepository insightRepository;
    private final AgentTaskService taskService;

    @Scheduled(fixedRate = 300000, initialDelay = 30000)
    @Transactional
    public void runScheduledDetection() {
        log.info("Running proactive intelligence detection across {} rules...", rules.size());
        for (ProactiveDetectionRule rule : rules) {
            try {
                List<AiProactiveInsight> generated = rule.evaluate();
                for (AiProactiveInsight insight : generated) {
                    if (insightRepository.findByDedupKey(insight.getDedupKey()).isEmpty()) {
                        insightRepository.save(insight);
                        log.info("Discovered new proactive insight: [{}] {}", insight.getCategory(), insight.getTitle());
                    }
                }
            } catch (Exception e) {
                log.warn("Proactive detection rule {} encountered error: {}", rule.getClass().getSimpleName(), e.getMessage());
            }
        }
    }

    @Transactional(readOnly = true)
    public Page<ProactiveInsightDto> getActiveInsights(User user, Pageable pageable) {
        String role = DynamicAgentToolRegistry.resolveRole(user);
        return insightRepository.findActiveForUserAndRole(user, role, InsightStatus.ACTIVE, pageable)
                .map(this::toDto);
    }

    @Transactional
    public void dismissInsight(UUID insightId, User user) {
        AiProactiveInsight insight = insightRepository.findById(insightId)
                .orElseThrow(() -> new IllegalArgumentException("Insight not found"));
        insight.setStatus(InsightStatus.DISMISSED);
        insight.setResolvedAt(LocalDateTime.now());
        insightRepository.save(insight);
    }

    @Transactional(readOnly = true)
    public Map<String, String> explainInsight(UUID insightId, User user) {
        AiProactiveInsight insight = insightRepository.findById(insightId)
                .orElseThrow(() -> new IllegalArgumentException("Insight not found"));

        if (insight.getTargetUser() != null && !insight.getTargetUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("You are not authorized to access this insight.");
        }

        String evidenceText = insight.getEvidence() != null && !insight.getEvidence().isBlank()
                ? insight.getEvidence()
                : "None recorded";
        String actionText = insight.getSuggestedAction() != null && !insight.getSuggestedAction().isBlank()
                ? insight.getSuggestedAction()
                : "Review recommendations and take operational steps.";

        String explanation = String.format(
                "This insight was detected because: %s. Supporting evidence: %s. Recommended: %s",
                insight.getSummary(),
                evidenceText,
                actionText
        );

        return Map.of("explanation", explanation);
    }

    @Transactional
    public TaskDetailDto actOnInsight(UUID insightId, User user) {
        AiProactiveInsight insight = insightRepository.findById(insightId)
                .orElseThrow(() -> new IllegalArgumentException("Insight not found"));

        insight.setStatus(InsightStatus.RESOLVED);
        insight.setResolvedAt(LocalDateTime.now());
        insightRepository.save(insight);

        String goal = insight.getSuggestedGoal() != null && !insight.getSuggestedGoal().isBlank()
                ? insight.getSuggestedGoal()
                : insight.getTitle();

        return taskService.createAndStartTask(new CreateTaskRequest(goal), user);
    }

    private ProactiveInsightDto toDto(AiProactiveInsight i) {
        return new ProactiveInsightDto(
                i.getId(),
                i.getTargetRole(),
                i.getCategory(),
                i.getTitle(),
                i.getSummary(),
                i.getEvidence(),
                i.getSuggestedAction(),
                i.getSuggestedGoal(),
                i.getPriority(),
                i.getStatus().name(),
                i.getCreatedAt() != null ? i.getCreatedAt().toString() : null
        );
    }
}
