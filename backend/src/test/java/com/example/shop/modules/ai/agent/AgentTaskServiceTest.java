package com.example.shop.modules.ai.agent;

import com.example.shop.modules.ai.agent.dto.CreateTaskRequest;
import com.example.shop.modules.ai.agent.dto.DecideApprovalRequest;
import com.example.shop.modules.ai.agent.dto.TaskDetailDto;
import com.example.shop.modules.ai.agent.entity.*;
import com.example.shop.modules.ai.agent.orchestrator.AgentTaskService;
import com.example.shop.modules.ai.agent.planner.AgentPlannerService;
import com.example.shop.modules.ai.agent.planner.PlanDraft;
import com.example.shop.modules.ai.agent.planner.StepDraft;
import com.example.shop.modules.ai.agent.repository.AiAgentApprovalRepository;
import com.example.shop.modules.ai.agent.repository.AiAgentStepRepository;
import com.example.shop.modules.ai.agent.repository.AiAgentTaskRepository;
import com.example.shop.modules.ai.agent.tool.DynamicAgentToolRegistry;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.role.entity.Role;
import com.example.shop.modules.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AgentTaskServiceTest {

    @Mock AiAgentTaskRepository taskRepository;
    @Mock AiAgentStepRepository stepRepository;
    @Mock AiAgentApprovalRepository approvalRepository;
    @Mock AgentPlannerService plannerService;
    @Mock DynamicAgentToolRegistry toolRegistry;

    private AgentTaskService taskService;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        taskService = new AgentTaskService(
                taskRepository,
                stepRepository,
                approvalRepository,
                plannerService,
                toolRegistry,
                mapper
        );
    }

    @Test
    @DisplayName("Autonomous task plans and executes read-only steps to completion")
    void taskPlansAndExecutesSuccessfully() {
        User user = createUser("USER");
        UUID taskId = UUID.randomUUID();

        PlanDraft plan = new PlanDraft(
                "Catalog Discovery Assistance",
                "Find dress and inspect wishlist",
                "Testing read steps",
                List.of(
                        new StepDraft(1, "Search store catalog", "search_products", Map.of("query", "dress"), false, null),
                        new StepDraft(2, "Inspect customer wishlist", "get_my_wishlist", Map.of(), false, null)
                )
        );

        when(plannerService.createPlan(any(), any(), any())).thenReturn(plan);
        when(taskRepository.save(any(AiAgentTask.class))).thenAnswer(inv -> {
            AiAgentTask t = inv.getArgument(0);
            if (t.getId() == null) t.setId(taskId);
            return t;
        });
        when(stepRepository.save(any(AiAgentStep.class))).thenAnswer(inv -> {
            AiAgentStep s = inv.getArgument(0);
            if (s.getId() == null) s.setId(UUID.randomUUID());
            return s;
        });

        AiAgentStep step1 = AiAgentStep.builder().id(UUID.randomUUID()).stepIndex(1).description("Search store catalog").toolName("search_products").status(StepStatus.PENDING).build();
        AiAgentStep step2 = AiAgentStep.builder().id(UUID.randomUUID()).stepIndex(2).description("Inspect wishlist").toolName("get_my_wishlist").status(StepStatus.PENDING).build();
        when(stepRepository.findByTaskOrderByStepIndexAsc(any())).thenReturn(List.of(step1, step2));

        when(toolRegistry.execute(eq("search_products"), any(), any())).thenReturn(ToolExecutionResult.readSuccess(Map.of("found", 1)));
        when(toolRegistry.execute(eq("get_my_wishlist"), any(), any())).thenReturn(ToolExecutionResult.readSuccess(Map.of("items", List.of())));

        TaskDetailDto result = taskService.createAndStartTask(new CreateTaskRequest("Find dress and inspect wishlist"), user);

        assertThat(result).isNotNull();
        assertThat(result.status()).isEqualTo("COMPLETED");
        verify(toolRegistry, times(2)).execute(any(), any(), any());
    }

    @Test
    @DisplayName("Task halts at WAITING_FOR_CONFIRMATION when step requires human approval")
    void taskHaltsForApprovalOnSensitiveMutation() {
        User seller = createUser("SELLER");
        UUID taskId = UUID.randomUUID();

        PlanDraft plan = new PlanDraft(
                "Product Creation Flow",
                "Create new product",
                "Testing approval gating",
                List.of(
                        new StepDraft(1, "Request product creation", "request_product_creation",
                                Map.of("productName", "Silk Scarf", "category", "Accessories", "price", 250000),
                                true, "Authorize product creation")
                )
        );

        when(plannerService.createPlan(any(), any(), any())).thenReturn(plan);
        when(taskRepository.save(any(AiAgentTask.class))).thenAnswer(inv -> {
            AiAgentTask t = inv.getArgument(0);
            if (t.getId() == null) t.setId(taskId);
            return t;
        });
        when(stepRepository.save(any(AiAgentStep.class))).thenAnswer(inv -> inv.getArgument(0));

        AiAgentStep sensitiveStep = AiAgentStep.builder()
                .id(UUID.randomUUID())
                .stepIndex(1)
                .description("Request product creation")
                .toolName("request_product_creation")
                .requiresApproval(true)
                .approvalStatus(ApprovalStatus.PENDING)
                .status(StepStatus.PENDING)
                .build();
        when(stepRepository.findByTaskOrderByStepIndexAsc(any())).thenReturn(List.of(sensitiveStep));

        TaskDetailDto result = taskService.createAndStartTask(new CreateTaskRequest("Create new silk scarf product"), seller);

        assertThat(result.status()).isEqualTo("WAITING_FOR_CONFIRMATION");
        verify(approvalRepository, atLeastOnce()).save(any(AiAgentApproval.class));
        verify(toolRegistry, never()).execute(any(), any(), any());
    }

    @Test
    @DisplayName("Deciding approval executes the halted step and resumes the task")
    void approvalDecisionResumesTask() {
        User seller = createUser("SELLER");
        UUID taskId = UUID.randomUUID();
        UUID approvalId = UUID.randomUUID();

        AiAgentTask task = AiAgentTask.builder().id(taskId).user(seller).role("SELLER").status(TaskStatus.WAITING_FOR_CONFIRMATION).build();
        AiAgentStep step = AiAgentStep.builder().id(UUID.randomUUID()).task(task).stepIndex(1).toolName("request_product_creation")
                .requiresApproval(true).approvalStatus(ApprovalStatus.PENDING).status(StepStatus.PENDING).build();
        LocalDateTime expiresAt = LocalDateTime.now().plusHours(1);
        String token = taskService.generateHmacSignature(
                seller.getId(),
                taskId,
                step.getId(),
                step.getToolName(),
                step.getToolArguments(),
                expiresAt
        );
        AiAgentApproval approval = AiAgentApproval.builder()
                .id(approvalId)
                .task(task)
                .step(step)
                .user(seller)
                .actionType("request_product_creation")
                .status(ApprovalStatus.PENDING)
                .token(token)
                .payload(step.getToolArguments())
                .expiresAt(expiresAt)
                .build();

        com.example.shop.modules.ai.agent.tool.AgentTool tool = mock(com.example.shop.modules.ai.agent.tool.AgentTool.class);
        when(tool.allowedRoles()).thenReturn(Set.of("SELLER"));
        when(toolRegistry.getTool("request_product_creation")).thenReturn(Optional.of(tool));

        when(approvalRepository.findById(approvalId)).thenReturn(Optional.of(approval));
        when(stepRepository.findByTaskOrderByStepIndexAsc(any())).thenReturn(List.of(step));
        when(taskRepository.save(any(AiAgentTask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.save(any(AiAgentStep.class))).thenAnswer(inv -> inv.getArgument(0));
        when(toolRegistry.execute(eq("request_product_creation"), any(), any())).thenReturn(ToolExecutionResult.mutationSuccess("Created", Map.of()));

        TaskDetailDto result = taskService.decideApproval(approvalId, new DecideApprovalRequest(true, "Looks good"), seller);

        assertThat(result.status()).isEqualTo("COMPLETED");
        assertThat(step.getStatus()).isEqualTo(StepStatus.COMPLETED);
        verify(toolRegistry, times(1)).execute(eq("request_product_creation"), any(), any());
    }

    @Test
    @DisplayName("Crash recovery sets interrupted mutation step to REQUIRES_RECONCILIATION")
    void crashRecoveryFlagsMutationsForReconciliation() {
        User seller = createUser("SELLER");
        UUID taskId = UUID.randomUUID();

        AiAgentTask stuckTask = AiAgentTask.builder().id(taskId).user(seller).role("SELLER").status(TaskStatus.EXECUTING).build();
        AiAgentStep executingMutationStep = AiAgentStep.builder()
                .id(UUID.randomUUID())
                .task(stuckTask)
                .stepIndex(1)
                .toolName("create_resale_request")
                .status(StepStatus.EXECUTING)
                .build();

        com.example.shop.modules.ai.agent.tool.AgentTool mutationTool = mock(com.example.shop.modules.ai.agent.tool.AgentTool.class);
        when(mutationTool.risk()).thenReturn(com.example.shop.modules.ai.agent.tool.ToolRisk.IMPORTANT_MUTATION);
        when(toolRegistry.getTool("create_resale_request")).thenReturn(Optional.of(mutationTool));

        when(taskRepository.findByStatus(TaskStatus.EXECUTING)).thenReturn(List.of(stuckTask));
        when(stepRepository.findByTaskOrderByStepIndexAsc(stuckTask)).thenReturn(List.of(executingMutationStep));
        when(taskRepository.save(any(AiAgentTask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.save(any(AiAgentStep.class))).thenAnswer(inv -> inv.getArgument(0));

        taskService.recoverStuckTasks();

        assertThat(executingMutationStep.getStatus()).isEqualTo(StepStatus.REQUIRES_RECONCILIATION);
        assertThat(stuckTask.getStatus()).isEqualTo(TaskStatus.PARTIALLY_COMPLETED);
        assertThat(stuckTask.getResultSummary()).contains("interrupted by server restart");
    }

    @Test
    @DisplayName("Resume task reconciles already-effected mutations without duplicate execution")
    void resumeTaskReconcilesAlreadyEffectedStep() {
        User seller = createUser("SELLER");
        UUID taskId = UUID.randomUUID();

        AiAgentTask task = AiAgentTask.builder().id(taskId).user(seller).role("SELLER").status(TaskStatus.PARTIALLY_COMPLETED).build();
        AiAgentStep step = AiAgentStep.builder()
                .id(UUID.randomUUID())
                .task(task)
                .stepIndex(1)
                .toolName("create_resale_request")
                .toolArguments("{\"supplierProductId\":\"sp-1\"}")
                .status(StepStatus.REQUIRES_RECONCILIATION)
                .build();

        when(taskRepository.findById(taskId)).thenReturn(Optional.of(task));
        when(stepRepository.findByTaskOrderByStepIndexAsc(task)).thenReturn(List.of(step));
        when(taskRepository.save(any(AiAgentTask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.save(any(AiAgentStep.class))).thenAnswer(inv -> inv.getArgument(0));

        // Authoritative state indicates mutation was already committed prior to crash!
        when(toolRegistry.isAlreadyEffected(eq("create_resale_request"), any(), eq(seller))).thenReturn(true);

        TaskDetailDto resumed = taskService.resumeTask(taskId, seller);

        assertThat(resumed.status()).isEqualTo("COMPLETED");
        assertThat(step.getStatus()).isEqualTo(StepStatus.COMPLETED);
        assertThat(step.getOutputData()).contains("Duplicate mutation prevented");
        // Verify tool was NOT executed again!
        verify(toolRegistry, never()).execute(eq("create_resale_request"), any(), any());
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
