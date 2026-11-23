package com.example.shop.modules.ai.agent;

import com.example.shop.modules.ai.agent.dto.DecideApprovalRequest;
import com.example.shop.modules.ai.agent.dto.TaskDetailDto;
import com.example.shop.modules.ai.agent.entity.*;
import com.example.shop.modules.ai.agent.orchestrator.AgentTaskService;
import com.example.shop.modules.ai.agent.planner.AgentPlannerService;
import com.example.shop.modules.ai.agent.repository.AiAgentApprovalRepository;
import com.example.shop.modules.ai.agent.repository.AiAgentStepRepository;
import com.example.shop.modules.ai.agent.repository.AiAgentTaskRepository;
import com.example.shop.modules.ai.agent.tool.DynamicAgentToolRegistry;
import com.example.shop.modules.role.entity.Role;
import com.example.shop.modules.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiAgentApprovalSecurityTest {

    @Mock AiAgentTaskRepository taskRepository;
    @Mock AiAgentStepRepository stepRepository;
    @Mock AiAgentApprovalRepository approvalRepository;
    @Mock AgentPlannerService plannerService;
    @Mock DynamicAgentToolRegistry toolRegistry;
    @org.mockito.Spy ObjectMapper mapper = new ObjectMapper();

    @InjectMocks
    private AgentTaskService agentTaskService;

    private User taskOwner;
    private User otherUser;
    private AiAgentTask task;
    private AiAgentStep step;
    private AiAgentApproval pendingApproval;

    @BeforeEach
    void setUp() {
        taskOwner = new User();
        taskOwner.setId(UUID.randomUUID());
        taskOwner.setEmail("owner@shop.local");
        Role sellerRole = new Role();
        sellerRole.setName("ROLE_SELLER");
        taskOwner.setRoles(List.of(sellerRole));

        otherUser = new User();
        otherUser.setId(UUID.randomUUID());
        otherUser.setEmail("intruder@shop.local");
        Role buyerRole = new Role();
        buyerRole.setName("ROLE_USER");
        otherUser.setRoles(List.of(buyerRole));

        task = AiAgentTask.builder()
                .id(UUID.randomUUID())
                .user(taskOwner)
                .role("SELLER")
                .title("Sample Task")
                .goal("Execute high impact action")
                .status(TaskStatus.WAITING_FOR_CONFIRMATION)
                .currentStepIndex(0)
                .build();

        step = AiAgentStep.builder()
                .id(UUID.randomUUID())
                .task(task)
                .stepIndex(0)
                .description("Action requiring human authorization")
                .toolName("claim_delivery_order")
                .toolArguments("{\"orderId\":123}")
                .status(StepStatus.PENDING)
                .requiresApproval(true)
                .approvalStatus(ApprovalStatus.PENDING)
                .build();

        LocalDateTime expiresAt = LocalDateTime.now().plusMinutes(30);
        String token = agentTaskService.generateHmacSignature(
                taskOwner.getId(),
                task.getId(),
                step.getId(),
                step.getToolName(),
                step.getToolArguments(),
                expiresAt
        );

        pendingApproval = AiAgentApproval.builder()
                .id(UUID.randomUUID())
                .task(task)
                .step(step)
                .user(taskOwner)
                .actionType("claim_delivery_order")
                .actionSummary("Authorize claim")
                .impactLevel(ImpactLevel.HIGH)
                .payload("{\"orderId\":123}")
                .status(ApprovalStatus.PENDING)
                .token(token)
                .expiresAt(expiresAt)
                .build();
    }

    @Test
    @DisplayName("Unauthorized user cannot decide approval for another user's task")
    void otherUserCannotDecideApproval() {
        when(approvalRepository.findById(pendingApproval.getId())).thenReturn(Optional.of(pendingApproval));

        DecideApprovalRequest req = new DecideApprovalRequest(true, null);

        assertThatThrownBy(() -> agentTaskService.decideApproval(pendingApproval.getId(), req, otherUser))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("not authorized");
    }

    @Test
    @DisplayName("Cannot decide approval that has already been decided")
    void cannotDecideAlreadyDecidedApproval() {
        pendingApproval.setStatus(ApprovalStatus.APPROVED);
        when(approvalRepository.findById(pendingApproval.getId())).thenReturn(Optional.of(pendingApproval));

        DecideApprovalRequest req = new DecideApprovalRequest(true, null);

        assertThatThrownBy(() -> agentTaskService.decideApproval(pendingApproval.getId(), req, taskOwner))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already been APPROVED");
    }

    @Test
    @DisplayName("Expired approval token cannot be approved after 30 minutes window")
    void expiredApprovalTokenIsRejected() {
        pendingApproval.setExpiresAt(LocalDateTime.now().minusMinutes(5));
        when(approvalRepository.findById(pendingApproval.getId())).thenReturn(Optional.of(pendingApproval));

        DecideApprovalRequest req = new DecideApprovalRequest(true, null);

        assertThatThrownBy(() -> agentTaskService.decideApproval(pendingApproval.getId(), req, taskOwner))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("expired");
    }

    @Test
    @DisplayName("Authorized user rejecting approval marks step SKIPPED and task PARTIALLY_COMPLETED")
    void authorizedUserRejectingApprovalPausesTaskGracefully() {
        when(approvalRepository.findById(pendingApproval.getId())).thenReturn(Optional.of(pendingApproval));
        when(stepRepository.findByTaskOrderByStepIndexAsc(task)).thenReturn(List.of(step));
        when(approvalRepository.findByTaskId(task.getId())).thenReturn(List.of());
        when(taskRepository.save(any(AiAgentTask.class))).thenAnswer(inv -> inv.getArgument(0));

        DecideApprovalRequest req = new DecideApprovalRequest(false, "User rejected action");

        TaskDetailDto result = agentTaskService.decideApproval(pendingApproval.getId(), req, taskOwner);

        assertThat(pendingApproval.getStatus()).isEqualTo(ApprovalStatus.REJECTED);
        assertThat(step.getStatus()).isEqualTo(StepStatus.SKIPPED);
        assertThat(result.status()).isEqualTo(TaskStatus.PARTIALLY_COMPLETED.name());
        assertThat(result.resultSummary()).contains("user rejected approval step");
    }

    @Test
    @DisplayName("Modifying step payload after approval creation throws SecurityException")
    void tamperedPayloadThrowsSecurityException() {
        step.setToolArguments("{\"orderId\":999,\"tampered\":true}");
        when(approvalRepository.findById(pendingApproval.getId())).thenReturn(Optional.of(pendingApproval));

        DecideApprovalRequest req = new DecideApprovalRequest(true, null);

        assertThatThrownBy(() -> agentTaskService.decideApproval(pendingApproval.getId(), req, taskOwner))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("integrity violation");
    }

    @Test
    @DisplayName("Approving a cancelled task is rejected")
    void cancelledTaskCannotBeApproved() {
        task.setStatus(TaskStatus.CANCELLED);
        when(approvalRepository.findById(pendingApproval.getId())).thenReturn(Optional.of(pendingApproval));

        DecideApprovalRequest req = new DecideApprovalRequest(true, null);

        assertThatThrownBy(() -> agentTaskService.decideApproval(pendingApproval.getId(), req, taskOwner))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("cancelled task");
    }

    @Test
    @DisplayName("Cancelling a task automatically rejects and invalidates all pending approvals")
    void cancelTaskInvalidatesPendingApprovals() {
        when(taskRepository.findById(task.getId())).thenReturn(Optional.of(task));
        when(taskRepository.save(any(AiAgentTask.class))).thenAnswer(inv -> inv.getArgument(0));
        when(approvalRepository.findByTaskId(task.getId())).thenReturn(List.of(pendingApproval));
        when(stepRepository.findByTaskOrderByStepIndexAsc(task)).thenReturn(List.of(step));

        TaskDetailDto cancelled = agentTaskService.cancelTask(task.getId(), taskOwner);

        assertThat(cancelled.status()).isEqualTo(TaskStatus.CANCELLED.name());
        assertThat(pendingApproval.getStatus()).isEqualTo(ApprovalStatus.REJECTED);
    }

    @Test
    @DisplayName("Forged or tampered cryptographic token signature throws SecurityException")
    void tamperedTokenSignatureThrowsSecurityException() {
        pendingApproval.setToken("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef");
        when(approvalRepository.findById(pendingApproval.getId())).thenReturn(Optional.of(pendingApproval));

        DecideApprovalRequest req = new DecideApprovalRequest(true, null);

        assertThatThrownBy(() -> agentTaskService.decideApproval(pendingApproval.getId(), req, taskOwner))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("signature verification failed");
    }

    @Test
    @DisplayName("Role revoked between approval creation and decision throws AccessDeniedException")
    void roleRevokedThrowsAccessDeniedException() {
        // User had role when approval was created, but now roles are empty or changed to ROLE_USER
        Role buyerRole = new Role();
        buyerRole.setName("ROLE_USER");
        taskOwner.setRoles(List.of(buyerRole));

        // Tool requires ROLE_SHIPPER
        com.example.shop.modules.ai.agent.tool.AgentTool tool = org.mockito.Mockito.mock(com.example.shop.modules.ai.agent.tool.AgentTool.class);
        when(tool.allowedRoles()).thenReturn(java.util.Set.of("SHIPPER"));
        when(toolRegistry.getTool("claim_delivery_order")).thenReturn(Optional.of(tool));
        when(approvalRepository.findById(pendingApproval.getId())).thenReturn(Optional.of(pendingApproval));

        DecideApprovalRequest req = new DecideApprovalRequest(true, null);

        assertThatThrownBy(() -> agentTaskService.decideApproval(pendingApproval.getId(), req, taskOwner))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("revoked");
    }

    @Test
    @DisplayName("Dynamic argument resolution extracts values from previous step JSON outputs")
    void dynamicArgumentResolutionResolvesStepOutputs() {
        Map<String, Object> rawArgs = Map.of(
                "productId", "{{step1[0].productID}}",
                "quantity", 2
        );
        Map<String, Object> context = Map.of(
                "step1", List.of(Map.of("productID", "prod-autumn-coat", "name", "Autumn Coat", "price", 450000.0))
        );

        Map<String, Object> resolved = agentTaskService.resolveDynamicArguments(rawArgs, context, null);

        assertThat(resolved.get("productId")).isEqualTo("prod-autumn-coat");
        assertThat(resolved.get("quantity")).isEqualTo(2);
    }
}
