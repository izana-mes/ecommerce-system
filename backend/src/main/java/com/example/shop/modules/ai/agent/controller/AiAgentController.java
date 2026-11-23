package com.example.shop.modules.ai.agent.controller;

import com.example.shop.modules.ai.agent.dto.CreateTaskRequest;
import com.example.shop.modules.ai.agent.dto.DecideApprovalRequest;
import com.example.shop.modules.ai.agent.dto.TaskDetailDto;
import com.example.shop.modules.ai.agent.orchestrator.AgentTaskService;
import com.example.shop.modules.ai.agent.proactive.ProactiveIntelligenceService;
import com.example.shop.modules.ai.agent.proactive.dto.ProactiveInsightDto;
import com.example.shop.modules.user.entity.User;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/ai/agent")
@RequiredArgsConstructor
@Slf4j
public class AiAgentController {

    private final AgentTaskService taskService;
    private final ProactiveIntelligenceService proactiveService;

    @PostMapping("/tasks")
    public ResponseEntity<?> createTask(
            @Valid @RequestBody CreateTaskRequest request,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required to create agent tasks."));
        }
        try {
            TaskDetailDto task = taskService.createAndStartTask(request, user);
            return ResponseEntity.ok(task);
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("Failed to create agent task: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(Map.of("error", "Failed to start agent task: " + e.getMessage()));
        }
    }

    @GetMapping("/tasks")
    public ResponseEntity<?> listTasks(
            @AuthenticationPrincipal User user,
            Pageable pageable
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required."));
        }
        Page<TaskDetailDto> tasks = taskService.listTasks(user, pageable);
        return ResponseEntity.ok(tasks);
    }

    @GetMapping("/tasks/{id}")
    public ResponseEntity<?> getTask(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required."));
        }
        try {
            return ResponseEntity.ok(taskService.getTask(id, user));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/tasks/{id}/cancel")
    public ResponseEntity<?> cancelTask(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required."));
        }
        try {
            return ResponseEntity.ok(taskService.cancelTask(id, user));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/tasks/{id}/resume")
    public ResponseEntity<?> resumeTask(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required."));
        }
        try {
            return ResponseEntity.ok(taskService.resumeTask(id, user));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/approvals/{id}/decide")
    public ResponseEntity<?> decideApproval(
            @PathVariable UUID id,
            @RequestBody DecideApprovalRequest req,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required."));
        }
        try {
            return ResponseEntity.ok(taskService.decideApproval(id, req, user));
        } catch (AccessDeniedException | SecurityException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/insights")
    public ResponseEntity<?> getInsights(
            @AuthenticationPrincipal User user,
            Pageable pageable
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required."));
        }
        Page<ProactiveInsightDto> insights = proactiveService.getActiveInsights(user, pageable);
        return ResponseEntity.ok(insights);
    }

    @PostMapping("/insights/{id}/dismiss")
    public ResponseEntity<?> dismissInsight(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required."));
        }
        try {
            proactiveService.dismissInsight(id, user);
            return ResponseEntity.ok(Map.of("success", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/insights/{id}/act")
    public ResponseEntity<?> actOnInsight(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required."));
        }
        try {
            return ResponseEntity.ok(proactiveService.actOnInsight(id, user));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/insights/{id}/explain")
    public ResponseEntity<?> explainInsight(
            @PathVariable UUID id,
            @AuthenticationPrincipal User user
    ) {
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Sign-in required."));
        }
        try {
            return ResponseEntity.ok(proactiveService.explainInsight(id, user));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(404).body(Map.of("error", e.getMessage()));
        }
    }
}
