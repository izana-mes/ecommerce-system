package com.example.shop.modules.ai.agent.automation;

import com.example.shop.common.exception.BusinessException;
import com.example.shop.modules.ai.agent.automation.dto.AutomationExecutionDto;
import com.example.shop.modules.ai.agent.automation.dto.AutomationRuleDto;
import com.example.shop.modules.ai.agent.automation.dto.CreateAutomationRuleRequest;
import com.example.shop.modules.ai.agent.dto.CreateTaskRequest;
import com.example.shop.modules.ai.agent.dto.TaskDetailDto;
import com.example.shop.modules.ai.agent.entity.AiAutomationExecution;
import com.example.shop.modules.ai.agent.entity.AiAutomationRule;
import com.example.shop.modules.ai.agent.entity.AutomationTriggerType;
import com.example.shop.modules.ai.agent.orchestrator.AgentTaskService;
import com.example.shop.modules.ai.agent.repository.AiAutomationExecutionRepository;
import com.example.shop.modules.ai.agent.repository.AiAutomationRuleRepository;
import com.example.shop.modules.user.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AutomationRuleService {

    private final AiAutomationRuleRepository ruleRepository;
    private final AiAutomationExecutionRepository executionRepository;
    private final AgentTaskService taskService;

    @Transactional
    public AutomationRuleDto createRule(CreateAutomationRuleRequest req, User user) {
        if (user == null) {
            throw new BusinessException("Sign-in required", HttpStatus.UNAUTHORIZED);
        }
        AiAutomationRule rule = AiAutomationRule.builder()
                .user(user)
                .name(req.name())
                .description(req.description())
                .triggerType(req.triggerType() != null ? req.triggerType() : AutomationTriggerType.SCHEDULE)
                .triggerConfig(req.triggerConfig())
                .actionGoal(req.actionGoal())
                .isEnabled(true)
                .runCount(0L)
                .build();
        rule = ruleRepository.save(rule);
        return AutomationRuleDto.from(rule);
    }

    @Transactional(readOnly = true)
    public Page<AutomationRuleDto> listRules(User user, Pageable pageable) {
        if (user == null) {
            throw new BusinessException("Sign-in required", HttpStatus.UNAUTHORIZED);
        }
        return ruleRepository.findByUserOrderByCreatedAtDesc(user, pageable)
                .map(AutomationRuleDto::from);
    }

    @Transactional(readOnly = true)
    public AutomationRuleDto getRule(UUID id, User user) {
        if (user == null) {
            throw new BusinessException("Sign-in required", HttpStatus.UNAUTHORIZED);
        }
        AiAutomationRule rule = ruleRepository.findByIdAndUser(id, user)
                .orElseThrow(() -> new BusinessException("Automation rule not found or access denied", HttpStatus.NOT_FOUND));
        return AutomationRuleDto.from(rule);
    }

    @Transactional
    public AutomationRuleDto enableRule(UUID id, User user) {
        if (user == null) {
            throw new BusinessException("Sign-in required", HttpStatus.UNAUTHORIZED);
        }
        AiAutomationRule rule = ruleRepository.findByIdAndUser(id, user)
                .orElseThrow(() -> new BusinessException("Automation rule not found or access denied", HttpStatus.NOT_FOUND));
        rule.setEnabled(true);
        rule = ruleRepository.save(rule);
        return AutomationRuleDto.from(rule);
    }

    @Transactional
    public AutomationRuleDto disableRule(UUID id, User user) {
        if (user == null) {
            throw new BusinessException("Sign-in required", HttpStatus.UNAUTHORIZED);
        }
        AiAutomationRule rule = ruleRepository.findByIdAndUser(id, user)
                .orElseThrow(() -> new BusinessException("Automation rule not found or access denied", HttpStatus.NOT_FOUND));
        rule.setEnabled(false);
        rule = ruleRepository.save(rule);
        return AutomationRuleDto.from(rule);
    }

    @Transactional
    public void deleteRule(UUID id, User user) {
        if (user == null) {
            throw new BusinessException("Sign-in required", HttpStatus.UNAUTHORIZED);
        }
        AiAutomationRule rule = ruleRepository.findByIdAndUser(id, user)
                .orElseThrow(() -> new BusinessException("Automation rule not found or access denied", HttpStatus.NOT_FOUND));
        ruleRepository.delete(rule);
    }

    @Transactional(readOnly = true)
    public Page<AutomationExecutionDto> listExecutions(UUID ruleId, User user, Pageable pageable) {
        if (user == null) {
            throw new BusinessException("Sign-in required", HttpStatus.UNAUTHORIZED);
        }
        AiAutomationRule rule = ruleRepository.findByIdAndUser(ruleId, user)
                .orElseThrow(() -> new BusinessException("Automation rule not found or access denied", HttpStatus.NOT_FOUND));
        return executionRepository.findByRuleOrderByTriggeredAtDesc(rule, pageable)
                .map(AutomationExecutionDto::from);
    }

    @Scheduled(fixedRate = 60000, initialDelay = 120000)
    public void runScheduledRules() {
        List<AiAutomationRule> rules = ruleRepository.findByIsEnabledTrueAndTriggerType(AutomationTriggerType.SCHEDULE);
        for (AiAutomationRule rule : rules) {
            AiAutomationExecution execution = null;
            try {
                execution = AiAutomationExecution.builder()
                        .rule(rule)
                        .status("RUNNING")
                        .triggeredAt(LocalDateTime.now())
                        .build();
                execution = executionRepository.save(execution);

                TaskDetailDto task = taskService.createAndStartTask(
                        new CreateTaskRequest(rule.getActionGoal(), null),
                        rule.getUser()
                );

                execution.setStatus("COMPLETED");
                if (task != null) {
                    execution.setTaskId(task.id());
                    execution.setResultSummary(task.resultSummary());
                }
                executionRepository.save(execution);

                rule.setLastRunAt(LocalDateTime.now());
                rule.setRunCount(rule.getRunCount() + 1);
                ruleRepository.save(rule);
            } catch (Exception e) {
                log.error("Execution failed for rule id {}: {}", rule.getId(), e.getMessage(), e);
                if (execution != null) {
                    execution.setStatus("FAILED");
                    execution.setResultSummary(e.getMessage());
                    try {
                        executionRepository.save(execution);
                    } catch (Exception saveEx) {
                        log.error("Failed to save failed execution status for rule id {}: {}", rule.getId(), saveEx.getMessage());
                    }
                }
            }
        }
    }
}
