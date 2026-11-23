package com.example.shop.modules.ai.agent.automation;

import com.example.shop.modules.ai.agent.automation.dto.AutomationExecutionDto;
import com.example.shop.modules.ai.agent.automation.dto.AutomationRuleDto;
import com.example.shop.modules.ai.agent.automation.dto.CreateAutomationRuleRequest;
import com.example.shop.modules.user.entity.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/ai/agent/automations")
@RequiredArgsConstructor
@Slf4j
public class AutomationRuleController {

    private final AutomationRuleService automationRuleService;

    @PostMapping
    public ResponseEntity<?> createRule(
            @Valid @RequestBody CreateAutomationRuleRequest request,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sign-in required."));
        }
        AutomationRuleDto rule = automationRuleService.createRule(request, user);
        return ResponseEntity.ok(rule);
    }

    @GetMapping
    public ResponseEntity<?> listRules(
            @AuthenticationPrincipal User user,
            Pageable pageable
    ) {
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sign-in required."));
        }
        Page<AutomationRuleDto> rules = automationRuleService.listRules(user, pageable);
        return ResponseEntity.ok(rules);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getRule(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sign-in required."));
        }
        AutomationRuleDto rule = automationRuleService.getRule(id, user);
        return ResponseEntity.ok(rule);
    }

    @PutMapping("/{id}/enable")
    public ResponseEntity<?> enableRule(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sign-in required."));
        }
        AutomationRuleDto rule = automationRuleService.enableRule(id, user);
        return ResponseEntity.ok(rule);
    }

    @PutMapping("/{id}/disable")
    public ResponseEntity<?> disableRule(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sign-in required."));
        }
        AutomationRuleDto rule = automationRuleService.disableRule(id, user);
        return ResponseEntity.ok(rule);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteRule(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sign-in required."));
        }
        automationRuleService.deleteRule(id, user);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/executions")
    public ResponseEntity<?> listExecutions(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user,
            Pageable pageable
    ) {
        if (user == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "Sign-in required."));
        }
        Page<AutomationExecutionDto> executions = automationRuleService.listExecutions(id, user, pageable);
        return ResponseEntity.ok(executions);
    }
}
