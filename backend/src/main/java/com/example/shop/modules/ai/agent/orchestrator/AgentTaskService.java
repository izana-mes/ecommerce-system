package com.example.shop.modules.ai.agent.orchestrator;

import com.example.shop.modules.ai.agent.dto.*;
import com.example.shop.modules.ai.agent.entity.*;
import com.example.shop.modules.ai.agent.planner.AgentPlannerService;
import com.example.shop.modules.ai.agent.planner.PlanDraft;
import com.example.shop.modules.ai.agent.planner.StepDraft;
import com.example.shop.modules.ai.agent.repository.AiAgentApprovalRepository;
import com.example.shop.modules.ai.agent.repository.AiAgentStepRepository;
import com.example.shop.modules.ai.agent.repository.AiAgentTaskRepository;
import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.DynamicAgentToolRegistry;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.ai.agent.tool.ToolRisk;
import com.example.shop.modules.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class AgentTaskService {

    private final AiAgentTaskRepository taskRepository;
    private final AiAgentStepRepository stepRepository;
    private final AiAgentApprovalRepository approvalRepository;
    private final AgentPlannerService plannerService;
    private final DynamicAgentToolRegistry toolRegistry;
    private final ObjectMapper mapper;

    @Value("${agent.security.hmac-secret:antigravity-ai-agent-hmac-sha256-production-secret-token-key-2026}")
    private String hmacSecret = "antigravity-ai-agent-hmac-sha256-production-secret-token-key-2026";

    @Transactional
    public TaskDetailDto createAndStartTask(CreateTaskRequest request, User user) {
        String role = DynamicAgentToolRegistry.resolveRole(user);
        String goal = request.goal().trim();

        // 1. Autonomous Planning
        PlanDraft plan = plannerService.createPlan(goal, user, request.context());

        // 2. Persist Task
        AiAgentTask task = AiAgentTask.builder()
                .user(user)
                .role(role)
                .title(plan.title())
                .goal(goal)
                .status(TaskStatus.TASK_ANALYZING)
                .executionPlan(json(plan))
                .currentStepIndex(0)
                .build();
        task = taskRepository.save(task);

        // 3. Persist Steps
        List<AiAgentStep> steps = new ArrayList<>();
        for (StepDraft sd : plan.steps()) {
            AiAgentStep step = AiAgentStep.builder()
                    .task(task)
                    .stepIndex(sd.stepIndex())
                    .description(sd.description())
                    .toolName(sd.toolName())
                    .toolArguments(json(sd.toolArguments()))
                    .status(StepStatus.PENDING)
                    .requiresApproval(sd.requiresApproval())
                    .approvalStatus(sd.requiresApproval() ? ApprovalStatus.PENDING : ApprovalStatus.NONE)
                    .build();
            steps.add(stepRepository.save(step));
        }
        task.setSteps(steps);
        task.setStatus(TaskStatus.PLAN_READY);
        task = taskRepository.save(task);

        // 4. Begin Execution
        return executeTask(task, user);
    }

    @Transactional
    public TaskDetailDto executeTask(AiAgentTask task, User user) {
        AgentExecutionBudget budget = new AgentExecutionBudget();
        long startTime = System.currentTimeMillis();
        int toolCalls = 0;

        task.setStatus(TaskStatus.EXECUTING);
        task = taskRepository.save(task);

        List<AiAgentStep> steps = stepRepository.findByTaskOrderByStepIndexAsc(task);
        boolean waitingForApproval = false;
        boolean hasFailures = false;
        StringBuilder executionSummary = new StringBuilder();

        // Preserve accumulated context across step execution and across resumed tasks
        Map<String, Object> executionContext = new LinkedHashMap<>();
        Object lastStepOutput = null;

        for (AiAgentStep s : steps) {
            if (s.getStatus() == StepStatus.COMPLETED && s.getOutputData() != null) {
                Object parsed = parseJson(s.getOutputData());
                executionContext.put("step" + s.getStepIndex(), parsed);
                lastStepOutput = parsed;
            }
        }

        for (AiAgentStep step : steps) {
            if (step.getStatus() == StepStatus.COMPLETED || step.getStatus() == StepStatus.SKIPPED) {
                continue;
            }

            if (System.currentTimeMillis() - startTime > budget.getMaxExecutionDurationMillis()) {
                log.warn("Task {} exceeded execution time limit", task.getId());
                hasFailures = true;
                break;
            }

            if (toolCalls >= budget.getMaxToolCalls()) {
                log.warn("Task {} exceeded tool call budget", task.getId());
                hasFailures = true;
                break;
            }

            // Resolve dynamic references from previous step outputs
            Map<String, Object> rawArgs = parseJsonMap(step.getToolArguments());
            Map<String, Object> args = resolveDynamicArguments(rawArgs, executionContext, lastStepOutput);
            String resolvedArgsJson = json(args);
            if (!Objects.equals(step.getToolArguments(), resolvedArgsJson)) {
                step.setToolArguments(resolvedArgsJson);
                stepRepository.save(step);
            }

            // Check Human-In-The-Loop Approval Gating
            if (Boolean.TRUE.equals(step.getRequiresApproval()) && step.getApprovalStatus() != ApprovalStatus.APPROVED) {
                createPendingApproval(task, step, user);
                task.setStatus(TaskStatus.WAITING_FOR_CONFIRMATION);
                task.setCurrentStepIndex(step.getStepIndex());
                taskRepository.save(task);
                waitingForApproval = true;
                break;
            }

            // Execute Step
            step.setStatus(StepStatus.EXECUTING);
            stepRepository.save(step);
            toolCalls++;

            ToolExecutionResult result = toolRegistry.execute(step.getToolName(), args, user);

            if (result.success()) {
                step.setStatus(StepStatus.COMPLETED);
                step.setOutputData(json(result.data()));
                step.setCompletedAt(LocalDateTime.now());
                stepRepository.save(step);
                executionContext.put("step" + step.getStepIndex(), result.data());
                lastStepOutput = result.data();
                executionSummary.append(String.format("Step %d (%s): %s\n", step.getStepIndex(), step.getDescription(), result.message()));
            } else {
                step.setStatus(StepStatus.FAILED);
                step.setErrorMessage(result.message());
                step.setCompletedAt(LocalDateTime.now());
                stepRepository.save(step);
                hasFailures = true;
                executionSummary.append(String.format("Step %d (%s) failed: %s\n", step.getStepIndex(), step.getDescription(), result.message()));
                break;
            }
        }

        if (waitingForApproval) {
            return toDto(task);
        }

        task.setCompletedAt(LocalDateTime.now());
        if (hasFailures) {
            boolean anyCompleted = steps.stream().anyMatch(s -> s.getStatus() == StepStatus.COMPLETED);
            task.setStatus(anyCompleted ? TaskStatus.PARTIALLY_COMPLETED : TaskStatus.FAILED);
        } else {
            task.setStatus(TaskStatus.COMPLETED);
        }

        task.setResultSummary(executionSummary.toString().trim());
        task = taskRepository.save(task);
        return toDto(task);
    }

    @Transactional
    public TaskDetailDto decideApproval(UUID approvalId, DecideApprovalRequest req, User user) {
        AiAgentApproval approval = approvalRepository.findById(approvalId)
                .orElseThrow(() -> new IllegalArgumentException("Approval request not found"));

        if (!approval.getUser().getId().equals(user.getId()) && !hasAdminRole(user)) {
            throw new AccessDeniedException("You are not authorized to decide this approval request");
        }

        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw new IllegalStateException("Approval request has already been " + approval.getStatus());
        }

        if (approval.getExpiresAt() != null && approval.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new IllegalStateException("Approval token has expired after 30 minutes. Please restart the task.");
        }

        AiAgentStep step = approval.getStep();
        AiAgentTask task = approval.getTask();

        if (task.getStatus() == TaskStatus.CANCELLED) {
            throw new IllegalStateException("Cannot decide approval on a cancelled task");
        }

        // 1. Constant-time cryptographic HMAC-SHA256 signature verification
        String expectedToken = generateHmacSignature(
                approval.getUser().getId(),
                task.getId(),
                step.getId(),
                step.getToolName(),
                approval.getPayload(),
                approval.getExpiresAt()
        );
        if (!MessageDigest.isEqual(expectedToken.getBytes(StandardCharsets.UTF_8), approval.getToken().getBytes(StandardCharsets.UTF_8))) {
            throw new SecurityException("Cryptographic approval token signature verification failed: token has been forged or tampered.");
        }

        // 2. Execution-time authorization re-verification: verify current user still possesses required authority
        Optional<AgentTool> toolOpt = toolRegistry.getTool(step.getToolName());
        if (toolOpt.isPresent()) {
            String currentRole = DynamicAgentToolRegistry.resolveRole(user);
            if (!DynamicAgentToolRegistry.isRoleAllowed(toolOpt.get(), currentRole) && !hasAdminRole(user)) {
                throw new AccessDeniedException("User role has changed or been revoked since approval was created. Execution denied.");
            }
        }

        // 3. Payload integrity check: verify step arguments have not been altered since approval creation
        if (!Objects.equals(approval.getPayload(), step.getToolArguments())) {
            throw new SecurityException("Approval payload integrity violation: tool arguments were modified after approval was requested.");
        }

        approval.setDecidedAt(LocalDateTime.now());
        if (req.approved()) {
            approval.setStatus(ApprovalStatus.APPROVED);
            step.setApprovalStatus(ApprovalStatus.APPROVED);
            approvalRepository.save(approval);
            stepRepository.save(step);

            // Resume task execution
            return executeTask(task, user);
        } else {
            approval.setStatus(ApprovalStatus.REJECTED);
            step.setApprovalStatus(ApprovalStatus.REJECTED);
            step.setStatus(StepStatus.SKIPPED);
            approvalRepository.save(approval);
            stepRepository.save(step);

            task.setStatus(TaskStatus.PARTIALLY_COMPLETED);
            task.setResultSummary("Task paused: user rejected approval step " + step.getStepIndex() + " (" + step.getDescription() + ").");
            taskRepository.save(task);
            return toDto(task);
        }
    }

    @Transactional
    public TaskDetailDto cancelTask(UUID taskId, User user) {
        AiAgentTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Task not found"));

        if (task.getUser() != null && !task.getUser().getId().equals(user.getId()) && !hasAdminRole(user)) {
            throw new AccessDeniedException("Not authorized to cancel this task");
        }

        task.setStatus(TaskStatus.CANCELLED);
        task.setCompletedAt(LocalDateTime.now());
        task.setResultSummary("Task was cancelled by user.");
        task = taskRepository.save(task);

        // Invalidate all pending approvals for this task
        List<AiAgentApproval> approvals = approvalRepository.findByTaskId(task.getId());
        for (AiAgentApproval app : approvals) {
            if (app.getStatus() == ApprovalStatus.PENDING) {
                app.setStatus(ApprovalStatus.REJECTED);
                app.setDecidedAt(LocalDateTime.now());
                approvalRepository.save(app);
            }
        }

        return toDto(task);
    }

    @Transactional
    public TaskDetailDto resumeTask(UUID taskId, User user) {
        AiAgentTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Task not found"));

        if (task.getUser() != null && !task.getUser().getId().equals(user.getId()) && !hasAdminRole(user)) {
            throw new AccessDeniedException("Not authorized to resume this task");
        }

        if (task.getStatus() != TaskStatus.PARTIALLY_COMPLETED && task.getStatus() != TaskStatus.WAITING_FOR_CONFIRMATION && task.getStatus() != TaskStatus.FAILED) {
            throw new IllegalStateException("Task is not in a resumable state (current status: " + task.getStatus() + ")");
        }

        List<AiAgentStep> steps = stepRepository.findByTaskOrderByStepIndexAsc(task);
        for (AiAgentStep step : steps) {
            if (step.getStatus() == StepStatus.REQUIRES_RECONCILIATION) {
                Map<String, Object> stepArgs = parseJsonMap(step.getToolArguments());
                boolean alreadyEffected = toolRegistry.isAlreadyEffected(step.getToolName(), stepArgs, user);
                if (alreadyEffected) {
                    step.setStatus(StepStatus.COMPLETED);
                    step.setOutputData(json(Map.of("reconciled", true, "message", "Authoritative state verified as already committed in database. Duplicate mutation prevented.")));
                    step.setErrorMessage(null);
                    step.setCompletedAt(LocalDateTime.now());
                    stepRepository.save(step);
                    log.info("Step {} ({}) reconciled as already committed in database. Duplicate mutation prevented.", step.getId(), step.getToolName());
                } else {
                    step.setStatus(StepStatus.PENDING);
                    step.setErrorMessage(null);
                    stepRepository.save(step);
                }
            } else if (step.getStatus() == StepStatus.FAILED && step.getErrorMessage() != null && step.getErrorMessage().contains("interrupted")) {
                step.setStatus(StepStatus.PENDING);
                step.setErrorMessage(null);
                stepRepository.save(step);
            }
        }

        task.setStatus(TaskStatus.EXECUTING);
        task.setCompletedAt(null);
        task = taskRepository.save(task);

        return executeTask(task, user);
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void recoverStuckTasks() {
        List<AiAgentTask> stuck = taskRepository.findByStatus(TaskStatus.EXECUTING);
        for (AiAgentTask task : stuck) {
            List<AiAgentStep> steps = stepRepository.findByTaskOrderByStepIndexAsc(task);
            int completedCount = 0;
            for (AiAgentStep step : steps) {
                if (step.getStatus() == StepStatus.COMPLETED) {
                    completedCount++;
                } else if (step.getStatus() == StepStatus.EXECUTING) {
                    Optional<AgentTool> toolOpt = toolRegistry.getTool(step.getToolName());
                    if (toolOpt.isPresent() && toolOpt.get().risk() != ToolRisk.READ_ONLY) {
                        step.setStatus(StepStatus.REQUIRES_RECONCILIATION);
                        step.setErrorMessage("Execution interrupted by application restart. Authoritative state reconciliation required prior to resume.");
                    } else {
                        step.setStatus(StepStatus.PENDING);
                        step.setErrorMessage("Execution interrupted by application restart. Read-only step queued for safe retry.");
                    }
                    step.setCompletedAt(LocalDateTime.now());
                    stepRepository.save(step);
                }
            }
            task.setStatus(TaskStatus.PARTIALLY_COMPLETED);
            task.setResultSummary("Task was interrupted by server restart (" + completedCount + " steps preserved). Safe to resume.");
            task.setCompletedAt(LocalDateTime.now());
            taskRepository.save(task);
            log.warn("Recovered stuck task {} on startup (preserved {} completed steps)", task.getId(), completedCount);
        }
    }

    @Transactional(readOnly = true)
    public TaskDetailDto getTask(UUID taskId, User user) {
        AiAgentTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new IllegalArgumentException("Task not found"));

        if (task.getUser() != null && !task.getUser().getId().equals(user.getId()) && !hasAdminRole(user)) {
            throw new AccessDeniedException("Not authorized to view this task");
        }
        return toDto(task);
    }

    @Transactional(readOnly = true)
    public Page<TaskDetailDto> listTasks(User user, Pageable pageable) {
        if (user == null || user.getId() == null) {
            throw new AccessDeniedException("Sign in required");
        }
        return taskRepository.findByUserOrderByCreatedAtDesc(user, pageable).map(this::toDto);
    }

    public String generateHmacSignature(UUID userId, UUID taskId, UUID stepId, String toolName, String payload, LocalDateTime expiresAt) {
        try {
            String data = (userId != null ? userId.toString() : "") + "|"
                    + (taskId != null ? taskId.toString() : "") + "|"
                    + (stepId != null ? stepId.toString() : "") + "|"
                    + (toolName != null ? toolName : "") + "|"
                    + (payload != null ? payload.trim() : "") + "|"
                    + (expiresAt != null ? expiresAt.toString() : "");
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec keySpec = new SecretKeySpec(hmacSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
            mac.init(keySpec);
            byte[] hash = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) hex.append('0');
                hex.append(h);
            }
            return hex.toString();
        } catch (Exception e) {
            throw new RuntimeException("Failed to generate HMAC approval signature", e);
        }
    }

    private void createPendingApproval(AiAgentTask task, AiAgentStep step, User user) {
        Optional<AiAgentApproval> existing = approvalRepository.findByTaskId(task.getId()).stream()
                .filter(a -> a.getStep().getId().equals(step.getId()) && a.getStatus() == ApprovalStatus.PENDING)
                .findFirst();

        if (existing.isPresent()) return;

        LocalDateTime expiresAt = LocalDateTime.now().plusMinutes(30);
        String token = generateHmacSignature(
                user != null ? user.getId() : null,
                task.getId(),
                step.getId(),
                step.getToolName(),
                step.getToolArguments(),
                expiresAt
        );

        AiAgentApproval approval = AiAgentApproval.builder()
                .task(task)
                .step(step)
                .user(user)
                .actionType(step.getToolName())
                .actionSummary("Authorize execution of " + step.getToolName() + ": " + step.getDescription())
                .impactLevel(ImpactLevel.HIGH)
                .payload(step.getToolArguments())
                .status(ApprovalStatus.PENDING)
                .token(token)
                .expiresAt(expiresAt)
                .build();
        approvalRepository.save(approval);
    }

    private TaskDetailDto toDto(AiAgentTask task) {
        List<AiAgentStep> steps = stepRepository.findByTaskOrderByStepIndexAsc(task);
        List<StepDetailDto> stepDtos = steps.stream().map(s -> new StepDetailDto(
                s.getId(),
                s.getStepIndex(),
                s.getDescription(),
                s.getToolName(),
                s.getStatus().name(),
                Boolean.TRUE.equals(s.getRequiresApproval()),
                s.getApprovalStatus().name(),
                s.getOutputData(),
                s.getErrorMessage()
        )).toList();

        List<ApprovalDetailDto> approvalDtos = approvalRepository.findByTaskId(task.getId()).stream()
                .filter(a -> a.getStatus() == ApprovalStatus.PENDING)
                .map(a -> new ApprovalDetailDto(
                        a.getId(),
                        task.getId(),
                        a.getStep().getId(),
                        a.getActionType(),
                        a.getActionSummary(),
                        a.getImpactLevel().name(),
                        a.getStatus().name(),
                        a.getToken(),
                        a.getExpiresAt()
                )).toList();

        return new TaskDetailDto(
                task.getId(),
                task.getRole(),
                task.getTitle(),
                task.getGoal(),
                task.getStatus().name(),
                task.getCurrentStepIndex(),
                task.getResultSummary(),
                stepDtos,
                approvalDtos,
                task.getCreatedAt() != null ? task.getCreatedAt().toString() : null,
                task.getCompletedAt() != null ? task.getCompletedAt().toString() : null
        );
    }

    private boolean hasAdminRole(User user) {
        return user != null && user.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    private String json(Object obj) {
        try {
            return mapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return mapper.readValue(json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private Object parseJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return mapper.readValue(json, Object.class);
        } catch (Exception e) {
            return json;
        }
    }

    public Map<String, Object> resolveDynamicArguments(Map<String, Object> rawArgs, Map<String, Object> context, Object lastStepOutput) {
        if (rawArgs == null || rawArgs.isEmpty()) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> resolved = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : rawArgs.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value instanceof String s) {
                if (s.startsWith("{{") && s.endsWith("}}")) {
                    String path = s.substring(2, s.length() - 2).trim();
                    Object extracted = extractValue(path, context, lastStepOutput);
                    resolved.put(key, extracted != null ? extracted : value);
                } else if ("auto".equalsIgnoreCase(s) || s.isBlank()) {
                    Object extracted = extractValueFromLastOutput(key, lastStepOutput);
                    resolved.put(key, extracted != null ? extracted : value);
                } else {
                    resolved.put(key, value);
                }
            } else {
                resolved.put(key, value);
            }
        }
        return resolved;
    }

    private Object extractValue(String path, Map<String, Object> context, Object lastStepOutput) {
        if (path == null || path.isBlank()) return null;

        if (path.startsWith("$prev")) {
            if (lastStepOutput == null) return null;
            String remainder = path.length() > 5 ? path.substring(5) : "";
            return evaluateJsonPath(mapper.valueToTree(lastStepOutput), remainder);
        }

        return evaluateJsonPath(mapper.valueToTree(context), path);
    }

    private Object extractValueFromLastOutput(String key, Object lastStepOutput) {
        if (lastStepOutput == null) return null;
        JsonNode node = mapper.valueToTree(lastStepOutput);
        if (node.isArray() && node.size() > 0) {
            return evaluateJsonPath(node.get(0), key);
        }
        return evaluateJsonPath(node, key);
    }

    private Object evaluateJsonPath(JsonNode root, String path) {
        if (root == null || root.isMissingNode() || root.isNull()) return null;
        if (path == null || path.isBlank() || path.equals(".")) {
            return convertJsonNode(root);
        }

        String p = path.startsWith(".") ? path.substring(1) : path;
        String[] parts = p.split("[\\[\\]\\.]+");
        JsonNode current = root;
        for (String part : parts) {
            if (part.isBlank()) continue;
            if (current == null || current.isMissingNode() || current.isNull()) {
                return null;
            }
            if (part.matches("\\d+")) {
                int idx = Integer.parseInt(part);
                current = current.path(idx);
            } else {
                JsonNode next = current.path(part);
                if (next.isMissingNode() || next.isNull()) {
                    Iterator<String> fieldNames = current.fieldNames();
                    boolean found = false;
                    while (fieldNames.hasNext()) {
                        String fn = fieldNames.next();
                        if (fn.equalsIgnoreCase(part)) {
                            next = current.path(fn);
                            found = true;
                            break;
                        }
                    }
                    if (!found) {
                        return null;
                    }
                }
                current = next;
            }
        }

        return convertJsonNode(current);
    }

    private Object convertJsonNode(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        if (node.isTextual()) return node.asText();
        if (node.isInt()) return node.asInt();
        if (node.isLong()) return node.asLong();
        if (node.isDouble() || node.isFloat()) return node.asDouble();
        if (node.isBoolean()) return node.asBoolean();
        return mapper.convertValue(node, Object.class);
    }
}
