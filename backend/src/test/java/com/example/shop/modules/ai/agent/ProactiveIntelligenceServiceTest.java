package com.example.shop.modules.ai.agent;

import com.example.shop.modules.ai.agent.dto.CreateTaskRequest;
import com.example.shop.modules.ai.agent.dto.TaskDetailDto;
import com.example.shop.modules.ai.agent.entity.AiProactiveInsight;
import com.example.shop.modules.ai.agent.entity.InsightStatus;
import com.example.shop.modules.ai.agent.orchestrator.AgentTaskService;
import com.example.shop.modules.ai.agent.proactive.ProactiveDetectionRule;
import com.example.shop.modules.ai.agent.proactive.ProactiveIntelligenceService;
import com.example.shop.modules.ai.agent.proactive.dto.ProactiveInsightDto;
import com.example.shop.modules.ai.agent.repository.AiProactiveInsightRepository;
import com.example.shop.modules.role.entity.Role;
import com.example.shop.modules.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProactiveIntelligenceServiceTest {

    @Mock ProactiveDetectionRule rule1;
    @Mock AiProactiveInsightRepository insightRepository;
    @Mock AgentTaskService taskService;

    private ProactiveIntelligenceService proactiveService;

    @BeforeEach
    void setUp() {
        proactiveService = new ProactiveIntelligenceService(List.of(rule1), insightRepository, taskService);
    }

    @Test
    @DisplayName("Scheduled detection deduplicates insights and prevents spamming")
    void scheduledDetectionDeduplicates() {
        AiProactiveInsight insight = AiProactiveInsight.builder()
                .id(UUID.randomUUID())
                .dedupKey("LOW_STOCK_PLATFORM_2026-11-23")
                .targetRole("ADMIN")
                .category("LOW_STOCK")
                .title("Low stock alert")
                .summary("5 items low")
                .status(InsightStatus.ACTIVE)
                .build();

        when(rule1.evaluate()).thenReturn(List.of(insight));
        // First run: not found in repository, save is called
        when(insightRepository.findByDedupKey("LOW_STOCK_PLATFORM_2026-11-23")).thenReturn(Optional.empty());

        proactiveService.runScheduledDetection();
        verify(insightRepository, times(1)).save(insight);

        // Second run: found in repository, save is skipped (deduplication)
        when(insightRepository.findByDedupKey("LOW_STOCK_PLATFORM_2026-11-23")).thenReturn(Optional.of(insight));
        proactiveService.runScheduledDetection();
        verify(insightRepository, times(1)).save(insight); // still 1
    }

    @Test
    @DisplayName("Act on insight triggers autonomous agent task and marks insight resolved")
    void actOnInsightCreatesTaskAndResolves() {
        User admin = createUser("ADMIN");
        UUID insightId = UUID.randomUUID();

        AiProactiveInsight insight = AiProactiveInsight.builder()
                .id(insightId)
                .dedupKey("MODERATION_2026-11-23")
                .targetRole("ADMIN")
                .category("MODERATION_BACKLOG")
                .title("Product Moderation Pending")
                .summary("3 pending items")
                .suggestedGoal("Review pending moderation requests")
                .status(InsightStatus.ACTIVE)
                .build();

        when(insightRepository.findById(insightId)).thenReturn(Optional.of(insight));
        when(taskService.createAndStartTask(any(CreateTaskRequest.class), eq(admin)))
                .thenReturn(new TaskDetailDto(UUID.randomUUID(), "ADMIN", "Review Plan", "Review pending moderation requests", "COMPLETED", 1, "Done", List.of(), List.of(), null, null));

        TaskDetailDto result = proactiveService.actOnInsight(insightId, admin);

        assertThat(result).isNotNull();
        assertThat(insight.getStatus()).isEqualTo(InsightStatus.RESOLVED);
        verify(taskService, times(1)).createAndStartTask(any(CreateTaskRequest.class), eq(admin));
        verify(insightRepository, times(1)).save(insight);
    }

    private User createUser(String roleName) {
        Role role = new Role();
        role.setName("ROLE_" + roleName);
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail(roleName.toLowerCase() + "@shop.local");
        user.setRoles(List.of(role));
        return user;
    }
}
