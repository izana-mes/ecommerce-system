package com.example.shop.modules.ai.agent;

import com.example.shop.modules.ai.agent.dto.CreateTaskRequest;
import com.example.shop.modules.ai.agent.dto.DecideApprovalRequest;
import com.example.shop.modules.ai.agent.dto.TaskDetailDto;
import com.example.shop.modules.ai.agent.entity.*;
import com.example.shop.modules.ai.agent.orchestrator.AgentTaskService;
import com.example.shop.modules.ai.agent.planner.AgentPlannerService;
import com.example.shop.modules.ai.agent.planner.PlanDraft;
import com.example.shop.modules.ai.agent.planner.StepDraft;
import com.example.shop.modules.ai.agent.proactive.rules.CustomerAbandonedCartRule;
import com.example.shop.modules.ai.agent.proactive.rules.SellerDelayedOrdersRule;
import com.example.shop.modules.ai.agent.proactive.rules.ShipperOverdueDeliveriesRule;
import com.example.shop.modules.ai.agent.repository.AiAgentApprovalRepository;
import com.example.shop.modules.ai.agent.repository.AiAgentStepRepository;
import com.example.shop.modules.ai.agent.repository.AiAgentTaskRepository;
import com.example.shop.modules.ai.agent.tool.DynamicAgentToolRegistry;
import com.example.shop.modules.ai.agent.tool.ToolExecutionResult;
import com.example.shop.modules.cart.repository.AbandonedCartCandidateProjection;
import com.example.shop.modules.cart.repository.CartItemRepository;
import com.example.shop.modules.role.entity.Role;
import com.example.shop.modules.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AiAgentAutonomousReasoningTest {

    @Mock AiAgentTaskRepository taskRepository;
    @Mock AiAgentStepRepository stepRepository;
    @Mock AiAgentApprovalRepository approvalRepository;
    @Mock AgentPlannerService plannerService;
    @Mock DynamicAgentToolRegistry toolRegistry;
    @Mock CartItemRepository cartItemRepository;
    @Mock JdbcTemplate jdbcTemplate;

    private AgentTaskService taskService;
    private final ObjectMapper mapper = new ObjectMapper();

    private User testUser;
    private UUID taskId;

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

        testUser = new User();
        testUser.setId(UUID.randomUUID());
        testUser.setEmail("customer@shop.local");
        Role role = new Role();
        role.setName("ROLE_USER");
        testUser.setRoles(List.of(role));

        taskId = UUID.randomUUID();
    }

    @Test
    @DisplayName("Autonomous parameter chaining: Step 2 and 3 dynamically resolve data from Step 1 output")
    void autonomousParameterChainingResolvesOutputAcrossSteps() {
        // Plan: Step 1 searches for product, Step 2 gets details using {{step1[0].productID}}, Step 3 adds to cart using {{$prev.productID}}
        PlanDraft plan = new PlanDraft(
                "Autonomous Purchase Preparation",
                "Find dress and add to cart",
                "Chained multi-step plan",
                List.of(
                        new StepDraft(1, "Search product catalog", "search_products", Map.of("query", "floral dress"), false, null),
                        new StepDraft(2, "Fetch product details", "get_product_details", Map.of("productId", "{{step1[0].productID}}"), false, null),
                        new StepDraft(3, "Add item to bag", "add_to_cart", Map.of("productId", "{{$prev.productID}}", "quantity", 1), false, null)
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

        AiAgentStep step1 = AiAgentStep.builder().id(UUID.randomUUID()).stepIndex(1).description("Search").toolName("search_products")
                .toolArguments("{\"query\":\"floral dress\"}").status(StepStatus.PENDING).build();
        AiAgentStep step2 = AiAgentStep.builder().id(UUID.randomUUID()).stepIndex(2).description("Details").toolName("get_product_details")
                .toolArguments("{\"productId\":\"{{step1[0].productID}}\"}").status(StepStatus.PENDING).build();
        AiAgentStep step3 = AiAgentStep.builder().id(UUID.randomUUID()).stepIndex(3).description("Add").toolName("add_to_cart")
                .toolArguments("{\"productId\":\"{{$prev.productID}}\",\"quantity\":1}").status(StepStatus.PENDING).build();

        when(stepRepository.findByTaskOrderByStepIndexAsc(any())).thenReturn(List.of(step1, step2, step3));

        // Step 1 mock output: list of products with productID "dress-vintage-99"
        when(toolRegistry.execute(eq("search_products"), any(), any())).thenReturn(
                ToolExecutionResult.readSuccess(List.of(Map.of("productID", "dress-vintage-99", "productName", "Vintage Floral Dress", "productPrice", 399000.0)))
        );

        // Step 2 mock output: single product with productID "dress-vintage-99"
        when(toolRegistry.execute(eq("get_product_details"), any(), any())).thenReturn(
                ToolExecutionResult.readSuccess(Map.of("productID", "dress-vintage-99", "stockQuantity", 15, "active", true))
        );

        // Step 3 mock output: cart item added
        when(toolRegistry.execute(eq("add_to_cart"), any(), any())).thenReturn(
                ToolExecutionResult.mutationSuccess("Added to cart", Map.of("productId", "dress-vintage-99", "quantity", 1))
        );

        TaskDetailDto result = taskService.createAndStartTask(new CreateTaskRequest("Find dress and add to cart"), testUser);

        assertThat(result.status()).isEqualTo("COMPLETED");

        // Verify Step 2 received the dynamically resolved productID from Step 1
        verify(toolRegistry).execute(eq("get_product_details"), argThat(args -> "dress-vintage-99".equals(args.get("productId"))), eq(testUser));

        // Verify Step 3 received the dynamically resolved productID from Step 2
        verify(toolRegistry).execute(eq("add_to_cart"), argThat(args -> "dress-vintage-99".equals(args.get("productId")) && Integer.valueOf(1).equals(args.get("quantity"))), eq(testUser));
    }

    @Test
    @DisplayName("Task resume after server restart skips already-completed steps to prevent duplicate mutations")
    void taskResumeSkipsCompletedSteps() {
        AiAgentTask task = AiAgentTask.builder()
                .id(taskId)
                .user(testUser)
                .role("CUSTOMER")
                .status(TaskStatus.PARTIALLY_COMPLETED)
                .build();

        // Step 1: COMPLETED mutation (e.g. added to cart)
        AiAgentStep step1 = AiAgentStep.builder()
                .id(UUID.randomUUID())
                .task(task)
                .stepIndex(1)
                .toolName("add_to_cart")
                .toolArguments("{\"productId\":\"prod-123\",\"quantity\":1}")
                .status(StepStatus.COMPLETED)
                .outputData("{\"productId\":\"prod-123\"}")
                .build();

        // Step 2: Interrupted by restart
        AiAgentStep step2 = AiAgentStep.builder()
                .id(UUID.randomUUID())
                .task(task)
                .stepIndex(2)
                .toolName("prepare_checkout_summary")
                .toolArguments("{}")
                .status(StepStatus.FAILED)
                .errorMessage("Execution interrupted by application restart. State preserved for safe inspection.")
                .build();

        when(taskRepository.findById(taskId)).thenReturn(Optional.of(task));
        when(taskRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stepRepository.findByTaskOrderByStepIndexAsc(task)).thenReturn(List.of(step1, step2));
        when(stepRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        when(toolRegistry.execute(eq("prepare_checkout_summary"), any(), any())).thenReturn(
                ToolExecutionResult.readSuccess(Map.of("totalAmount", 500000.0, "canCheckout", true))
        );

        TaskDetailDto resumed = taskService.resumeTask(taskId, testUser);

        assertThat(resumed.status()).isEqualTo("COMPLETED");

        // Verify Step 1 (mutation) was NOT repeated
        verify(toolRegistry, never()).execute(eq("add_to_cart"), any(), any());

        // Verify Step 2 was executed to completion
        verify(toolRegistry, times(1)).execute(eq("prepare_checkout_summary"), any(), any());
    }

    @Test
    @DisplayName("Proactive rules: CustomerAbandonedCartRule flags inactive carts")
    void customerAbandonedCartRuleGeneratesActiveInsight() {
        AbandonedCartCandidateProjection candidate = mock(AbandonedCartCandidateProjection.class);
        UUID customerId = UUID.randomUUID();
        when(candidate.getUserId()).thenReturn(customerId);
        when(candidate.getItemCount()).thenReturn(3);
        when(candidate.getTotalQuantity()).thenReturn(5);

        when(cartItemRepository.findAbandonedCartCandidates(any())).thenReturn(List.of(candidate));

        CustomerAbandonedCartRule rule = new CustomerAbandonedCartRule(cartItemRepository);
        List<AiProactiveInsight> insights = rule.evaluate();

        assertThat(insights).hasSize(1);
        assertThat(insights.get(0).getTargetRole()).isEqualTo("CUSTOMER");
        assertThat(insights.get(0).getTargetUser().getId()).isEqualTo(customerId);
        assertThat(insights.get(0).getCategory()).isEqualTo("ABANDONED_CART");
        assertThat(insights.get(0).getTitle()).contains("3 items in your bag");
    }

    @Test
    @DisplayName("Proactive rules: ShipperOverdueDeliveriesRule flags overdue deliveries")
    void shipperOverdueDeliveriesRuleGeneratesAlert() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class))).thenReturn(4L);

        ShipperOverdueDeliveriesRule rule = new ShipperOverdueDeliveriesRule(jdbcTemplate);
        List<AiProactiveInsight> insights = rule.evaluate();

        assertThat(insights).hasSize(1);
        assertThat(insights.get(0).getTargetRole()).isEqualTo("SHIPPER");
        assertThat(insights.get(0).getTitle()).contains("4 Assigned Shipments Passed Estimated Delivery Time");
        assertThat(insights.get(0).getPriority()).isEqualTo("HIGH");
    }

    @Test
    @DisplayName("Proactive rules: SellerDelayedOrdersRule flags orders exceeding 24h SLA")
    void sellerDelayedOrdersRuleGeneratesAlert() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class))).thenReturn(7L);

        SellerDelayedOrdersRule rule = new SellerDelayedOrdersRule(jdbcTemplate);
        List<AiProactiveInsight> insights = rule.evaluate();

        assertThat(insights).hasSize(1);
        assertThat(insights.get(0).getTargetRole()).isEqualTo("SELLER");
        assertThat(insights.get(0).getTitle()).contains("7 Orders In Processing For Over 24 Hours");
        assertThat(insights.get(0).getPriority()).isEqualTo("HIGH");
    }
}
