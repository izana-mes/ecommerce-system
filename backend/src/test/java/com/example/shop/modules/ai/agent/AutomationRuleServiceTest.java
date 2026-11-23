package com.example.shop.modules.ai.agent;

import com.example.shop.common.exception.BusinessException;
import com.example.shop.modules.ai.agent.automation.AutomationRuleService;
import com.example.shop.modules.ai.agent.automation.dto.AutomationRuleDto;
import com.example.shop.modules.ai.agent.automation.dto.CreateAutomationRuleRequest;
import com.example.shop.modules.ai.agent.entity.AiAutomationRule;
import com.example.shop.modules.ai.agent.entity.AutomationTriggerType;
import com.example.shop.modules.ai.agent.orchestrator.AgentTaskService;
import com.example.shop.modules.ai.agent.repository.AiAutomationExecutionRepository;
import com.example.shop.modules.ai.agent.repository.AiAutomationRuleRepository;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AutomationRuleServiceTest {

    @Mock
    private AiAutomationRuleRepository ruleRepository;

    @Mock
    private AiAutomationExecutionRepository executionRepository;

    @Mock
    private AgentTaskService taskService;

    private AutomationRuleService service;
    private User testUser;

    @BeforeEach
    void setUp() {
        service = new AutomationRuleService(ruleRepository, executionRepository, taskService);
        testUser = new User();
        testUser.setId(UUID.randomUUID());
        testUser.setEmail("seller@shop.com");
        Role r = new Role();
        r.setName("SELLER");
        testUser.setRoles(List.of(r));
    }

    @Test
    @DisplayName("Create automation rule saves entity and returns valid DTO")
    void createRule_savesAndReturnsDto() {
        CreateAutomationRuleRequest req = new CreateAutomationRuleRequest(
                "Low Stock Restock",
                "Automatically check stock",
                AutomationTriggerType.SCHEDULE,
                null,
                "Check low stock and request supplier restocking"
        );

        UUID ruleId = UUID.randomUUID();
        when(ruleRepository.save(any(AiAutomationRule.class))).thenAnswer(invocation -> {
            AiAutomationRule r = invocation.getArgument(0);
            r.setId(ruleId);
            r.setCreatedAt(LocalDateTime.now());
            return r;
        });

        AutomationRuleDto dto = service.createRule(req, testUser);

        assertThat(dto).isNotNull();
        assertThat(dto.id()).isEqualTo(ruleId);
        assertThat(dto.name()).isEqualTo("Low Stock Restock");
        assertThat(dto.actionGoal()).isEqualTo("Check low stock and request supplier restocking");
        assertThat(dto.isEnabled()).isTrue();
        verify(ruleRepository).save(any(AiAutomationRule.class));
    }

    @Test
    @DisplayName("List rules returns page of user rules")
    void listRules_returnsUserRules() {
        AiAutomationRule rule = AiAutomationRule.builder()
                .id(UUID.randomUUID())
                .user(testUser)
                .name("Daily Audit")
                .actionGoal("Audit catalog")
                .triggerType(AutomationTriggerType.SCHEDULE)
                .isEnabled(true)
                .runCount(5L)
                .createdAt(LocalDateTime.now())
                .build();

        when(ruleRepository.findByUserOrderByCreatedAtDesc(eq(testUser), any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(rule)));

        Page<AutomationRuleDto> page = service.listRules(testUser, PageRequest.of(0, 10));

        assertThat(page).hasSize(1);
        assertThat(page.getContent().get(0).name()).isEqualTo("Daily Audit");
        assertThat(page.getContent().get(0).runCount()).isEqualTo(5L);
    }

    @Test
    @DisplayName("Enable rule sets isEnabled to true")
    void enableRule_setsEnabledTrue() {
        UUID ruleId = UUID.randomUUID();
        AiAutomationRule rule = AiAutomationRule.builder()
                .id(ruleId)
                .user(testUser)
                .name("Stock Watch")
                .actionGoal("Restock")
                .triggerType(AutomationTriggerType.SCHEDULE)
                .isEnabled(false)
                .createdAt(LocalDateTime.now())
                .build();

        when(ruleRepository.findByIdAndUser(ruleId, testUser)).thenReturn(Optional.of(rule));
        when(ruleRepository.save(rule)).thenReturn(rule);

        AutomationRuleDto dto = service.enableRule(ruleId, testUser);

        assertThat(dto.isEnabled()).isTrue();
        assertThat(rule.isEnabled()).isTrue();
        verify(ruleRepository).save(rule);
    }

    @Test
    @DisplayName("Disable rule sets isEnabled to false")
    void disableRule_setsEnabledFalse() {
        UUID ruleId = UUID.randomUUID();
        AiAutomationRule rule = AiAutomationRule.builder()
                .id(ruleId)
                .user(testUser)
                .name("Stock Watch")
                .actionGoal("Restock")
                .triggerType(AutomationTriggerType.SCHEDULE)
                .isEnabled(true)
                .createdAt(LocalDateTime.now())
                .build();

        when(ruleRepository.findByIdAndUser(ruleId, testUser)).thenReturn(Optional.of(rule));
        when(ruleRepository.save(rule)).thenReturn(rule);

        AutomationRuleDto dto = service.disableRule(ruleId, testUser);

        assertThat(dto.isEnabled()).isFalse();
        assertThat(rule.isEnabled()).isFalse();
        verify(ruleRepository).save(rule);
    }

    @Test
    @DisplayName("Delete rule throws not found if not owned by user")
    void deleteRule_throwsIfNotOwner() {
        UUID ruleId = UUID.randomUUID();
        when(ruleRepository.findByIdAndUser(ruleId, testUser)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deleteRule(ruleId, testUser))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("not found");
        verify(ruleRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Delete rule deletes rule entity when owned")
    void deleteRule_deletesIfOwner() {
        UUID ruleId = UUID.randomUUID();
        AiAutomationRule rule = AiAutomationRule.builder()
                .id(ruleId)
                .user(testUser)
                .name("Rule to Delete")
                .actionGoal("Delete me")
                .triggerType(AutomationTriggerType.MANUAL)
                .isEnabled(true)
                .createdAt(LocalDateTime.now())
                .build();

        when(ruleRepository.findByIdAndUser(ruleId, testUser)).thenReturn(Optional.of(rule));

        service.deleteRule(ruleId, testUser);

        verify(ruleRepository).delete(rule);
    }
}
