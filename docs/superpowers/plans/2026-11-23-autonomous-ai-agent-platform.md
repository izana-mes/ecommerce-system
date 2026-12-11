# Autonomous AI Agent Platform Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Transform the ecommerce platform's AI assistant into an autonomous, proactive, goal-oriented AI agent platform supporting Customers, Sellers, Suppliers, Shippers, and Admins with dynamic capability discovery, task execution lifecycles, human-in-the-loop approvals, and event-driven proactive intelligence.

**Architecture:** Spring Boot central agent orchestration layer with an extensible dynamic tool registry and task lifecycle state machine (`TASK_CREATED` -> `COMPLETED`). Flyway schema migration `V63` persists tasks, execution steps, approval tokens, and proactive insights in PostgreSQL. A proactive detection engine schedules and filters business events with deduplication. Next.js frontend delivers a minimal, role-adaptive Agent Console with step tracking, approval previews, and proactive insight cards.

**Tech Stack:** Java 21, Spring Boot 3.2.3, Spring Data JPA, PostgreSQL 16, Flyway, Redis, RabbitMQ, Groq/Gemini AI APIs, Next.js 16 (App Router), React 19, TypeScript 5.

**Spec:** User request specification in project prompt.

## Global Constraints

- Backend persistence: PostgreSQL 16 via immutable Flyway migration `V63__ai_agent_platform.sql`.
- Strictly enforce backend security: verify authenticated principal, roles, and resource ownership on every tool invocation.
- Human-in-the-loop: sensitive mutations (`IMPORTANT_MUTATION`, `CRITICAL_FINANCIAL`) require expiring approval tokens and explicit confirmation.
- AI provider resilience: primary model with fallback, graceful degradation to deterministic planning/fallback if external LLMs are unreachable.
- Frontend: reuse existing styling/component conventions; no generic AI gradients or bloated decorative animations.
- Preserve all existing pre-existing uncommitted files and ecommerce business logic.

## Review Focus

1. Unauthorized tool execution: A customer attempting to call a seller or admin tool is blocked with `AccessDeniedException`.
2. Cross-tenant resource mutation: A seller attempting to mutate another seller's listing or view another seller's order is rejected with `AccessDeniedException`.
3. Unapproved mutation execution: A high-impact tool execution cannot run while approval status is `PENDING` or `REJECTED`.
4. Proactive insight spam: Event-driven and scheduled checks deduplicate via unique deterministic `dedup_key` within cooldown windows.
5. Plan execution timeout / loop: Task execution budget strictly limits planning iterations (max 5) and tool calls (max 10) to prevent infinite loops.

---

### Task 1: Database Migration V63 for Agent Platform

**Files:**
- Create: `backend/src/main/resources/db/migration/V63__ai_agent_platform.sql`

**Interfaces:**
- Produces: Tables `ai_agent_tasks`, `ai_agent_steps`, `ai_agent_approvals`, `ai_proactive_insights` with foreign keys and performance indexes.

- [ ] **Step 1: Write `V63__ai_agent_platform.sql`**
Define schemas for:
- `ai_agent_tasks`: `task_id` (UUID PK), `user_id` (UUID references users), `role` (VARCHAR 32), `title` (VARCHAR 255), `goal` (TEXT), `status` (VARCHAR 32), `execution_plan` (JSONB), `current_step_index` (INT), `result_summary` (TEXT), `created_at`, `updated_at`, `completed_at`.
- `ai_agent_steps`: `step_id` (UUID PK), `task_id` (UUID references ai_agent_tasks CASCADE), `step_index` (INT), `description` (TEXT), `tool_name` (VARCHAR 64), `tool_arguments` (JSONB), `status` (VARCHAR 32), `requires_approval` (BOOLEAN), `approval_status` (VARCHAR 32), `output_data` (JSONB), `error_message` (TEXT), `created_at`, `completed_at`.
- `ai_agent_approvals`: `approval_id` (UUID PK), `task_id` (UUID references ai_agent_tasks CASCADE), `step_id` (UUID references ai_agent_steps CASCADE), `user_id` (UUID references users), `action_type` (VARCHAR 64), `action_summary` (TEXT), `impact_level` (VARCHAR 32), `payload` (JSONB), `status` (VARCHAR 32), `token` (VARCHAR 64 UNIQUE), `expires_at`, `decided_at`.
- `ai_proactive_insights`: `insight_id` (UUID PK), `target_role` (VARCHAR 32), `target_user_id` (UUID references users), `category` (VARCHAR 64), `title` (VARCHAR 255), `summary` (TEXT), `evidence` (JSONB), `suggested_action` (TEXT), `suggested_goal` (TEXT), `status` (VARCHAR 32), `dedup_key` (VARCHAR 128 UNIQUE), `priority` (VARCHAR 16), `created_at`, `updated_at`, `resolved_at`.
- Add appropriate B-tree indexes for status, user, role, and dedup_key.

- [ ] **Step 2: Verify SQL syntax and Flyway compatibility**
Ensure PostgreSQL dialect compatibility, non-null constraints, and cascading deletes.

---

### Task 2: JPA Entities and Repositories for AI Agent Domain

**Files:**
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/TaskStatus.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/StepStatus.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/ApprovalStatus.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/ImpactLevel.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/InsightStatus.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/AiAgentTask.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/AiAgentStep.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/AiAgentApproval.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/AiProactiveInsight.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/repository/AiAgentTaskRepository.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/repository/AiAgentStepRepository.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/repository/AiAgentApprovalRepository.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/repository/AiProactiveInsightRepository.java`

**Interfaces:**
- Consumes: `com.example.shop.modules.user.entity.User`
- Produces: Repositories providing CRUD, pagination, and lookup by status, user, and dedup_key.

- [ ] **Step 1: Implement enum types and JPA Entities with Hibernate JSON mappings**
- [ ] **Step 2: Implement Spring Data JPA repositories with query methods**
- [ ] **Step 3: Run `mvn test-compile -Dcheckstyle.skip=true` to verify compilation**

---

### Task 3: Dynamic Tool Registry & Business Capabilities

**Files:**
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/ToolRisk.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/ToolDomain.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/ToolExecutionResult.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/AgentTool.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/DynamicAgentToolRegistry.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/impl/CustomerShoppingTools.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/impl/SellerManagementTools.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/impl/SupplierManagementTools.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/impl/ShipperManagementTools.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/impl/AdminManagementTools.java`

**Interfaces:**
- Consumes: Existing domain services (`ProductService`, `CartService`, `OrderService`, `WishlistService`, `SellerCatalogService`, `ResaleService`, `SupplierProductRepository`, `ShipperRealtimeService`, `AdminDashboardService`, `ProductChangeRequestRepository`).
- Produces: `DynamicAgentToolRegistry.getAvailableTools(User user)` and `DynamicAgentToolRegistry.execute(String toolName, Map<String, Object> input, User user)`.

- [ ] **Step 1: Define `AgentTool` interface and registry**
- [ ] **Step 2: Implement Customer tools** (Product search, inventory check, cart add/remove, checkout summary, wishlist)
- [ ] **Step 3: Implement Seller tools** (Inventory status, supplier offer search, resale request, description draft)
- [ ] **Step 4: Implement Supplier tools** (Incoming requests review, inventory overview, allocation tracking)
- [ ] **Step 5: Implement Shipper tools** (Assigned deliveries, delivery performance, issue reporting)
- [ ] **Step 6: Implement Admin tools** (Platform health metrics, moderation queue inspect, moderation decision)
- [ ] **Step 7: Enforce security & ownership checks inside every tool execution**

---

### Task 4: AI Provider Reasoning & Planning Layer

**Files:**
- Modify: `backend/src/main/java/com/example/shop/modules/ai/provider/AiProvider.java`
- Modify: `backend/src/main/java/com/example/shop/modules/ai/provider/GeminiAiProvider.java`
- Modify: `backend/src/main/java/com/example/shop/modules/ai/provider/GroqAiProvider.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/planner/AgentPlannerService.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/planner/PlanDraft.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/planner/StepDraft.java`

**Interfaces:**
- Consumes: `DynamicAgentToolRegistry`, `AiProvider`
- Produces: `AgentPlannerService.createPlan(String goal, User user)` returning validated `PlanDraft` with sequential steps.
- Failover: Fallback to deterministic planning templates when external LLM is offline.

- [ ] **Step 1: Add plan generation method with structured JSON output to `AiProvider`**
- [ ] **Step 2: Implement `AgentPlannerService` with prompt grounding and JSON schema parsing**
- [ ] **Step 3: Add deterministic fallback planner for common cross-domain goals**

---

### Task 5: Agent Task Lifecycle & Execution Engine

**Files:**
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/orchestrator/AgentExecutionBudget.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/orchestrator/AgentTaskService.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/dto/CreateTaskRequest.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/dto/TaskDetailDto.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/dto/StepDetailDto.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/dto/ApprovalDetailDto.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/dto/DecideApprovalRequest.java`

**Interfaces:**
- Produces: Task state machine (`TASK_CREATED` -> `TASK_ANALYZING` -> `PLAN_READY` -> `EXECUTING` -> `WAITING_FOR_CONFIRMATION` -> `VERIFYING` -> `COMPLETED`/`PARTIALLY_COMPLETED`/`FAILED`).
- Approval handling: Generates secure expiring tokens for `IMPORTANT_MUTATION` / `CRITICAL_FINANCIAL` actions.
- Recovery: Dynamically replans on recoverable errors up to execution budget.

- [ ] **Step 1: Write DTOs and execution budget policies**
- [ ] **Step 2: Implement `AgentTaskService` execution loop and step verification**
- [ ] **Step 3: Implement approval gating and continuation logic**
- [ ] **Step 4: Run backend unit/integration tests for task execution lifecycle**

---

### Task 6: Proactive Intelligence Layer

**Files:**
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/proactive/ProactiveDetectionRule.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/proactive/ProactiveIntelligenceService.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/proactive/rules/LowStockDetectionRule.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/proactive/rules/PendingModerationRule.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/proactive/rules/PendingResaleRequestsRule.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/proactive/rules/ShipperOverdueDeliveriesRule.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/proactive/dto/ProactiveInsightDto.java`

**Interfaces:**
- Produces: Scheduled operational checks with `dedup_key` hashing, cooldown thresholds, and role-scoped retrieval.
- APIs for users to list, dismiss, snooze, or convert an insight directly into an autonomous task.

- [ ] **Step 1: Implement `ProactiveDetectionRule` and rule implementations**
- [ ] **Step 2: Implement `ProactiveIntelligenceService` with scheduling and deduplication**
- [ ] **Step 3: Connect insight conversion to `AgentTaskService.createTask(...)`**

---

### Task 7: REST API Controller & Security Bindings

**Files:**
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/controller/AiAgentController.java`
- Modify: `backend/src/main/java/com/example/shop/config/SecurityConfig.java` (if needed for `/api/ai/agent/**` permissions)

**Interfaces:**
- `POST /api/ai/agent/tasks`: Create & start task
- `GET /api/ai/agent/tasks`: List user tasks (paginated)
- `GET /api/ai/agent/tasks/{id}`: Detailed task state and steps
- `POST /api/ai/agent/tasks/{id}/cancel`: Cancel active task
- `POST /api/ai/agent/approvals/{id}/decide`: Approve or reject pending step
- `GET /api/ai/agent/insights`: Get active proactive insights
- `POST /api/ai/agent/insights/{id}/dismiss`: Dismiss insight
- `POST /api/ai/agent/insights/{id}/act`: Automatically launch task from insight

- [ ] **Step 1: Implement `AiAgentController` with validation and `@AuthenticationPrincipal`**
- [ ] **Step 2: Ensure all endpoints reject unauthenticated or cross-tenant access**
- [ ] **Step 3: Test API bindings and HTTP response codes**

---

### Task 8: Frontend Role-Adaptive Agent Console

**Files:**
- Create: `frontend/types/ai-agent.ts`
- Create: `frontend/components/ai/AgentTaskTimeline.tsx`
- Create: `frontend/components/ai/AgentApprovalCard.tsx`
- Create: `frontend/components/ai/ProactiveInsightsFeed.tsx`
- Create: `frontend/components/ai/AgentConsole.tsx`
- Create: `frontend/components/ai/agent.css`
- Modify: `frontend/app/chatbot/page.tsx`
- Modify: `frontend/app/staff/chatbot/page.tsx`
- Create: `frontend/app/api/ai/agent/tasks/route.ts`
- Create: `frontend/app/api/ai/agent/tasks/[id]/route.ts`
- Create: `frontend/app/api/ai/agent/tasks/[id]/cancel/route.ts`
- Create: `frontend/app/api/ai/agent/approvals/[id]/decide/route.ts`
- Create: `frontend/app/api/ai/agent/insights/route.ts`
- Create: `frontend/app/api/ai/agent/insights/[id]/[action]/route.ts`

**Interfaces:**
- Consumes: Next.js backend proxy/API routes forwarding cookies to Spring Boot `/api/ai/agent/**`.
- Produces: Unified interactive UI with goal input, live progress step tracker, approval modal/card, verified results card, and proactive notifications.

- [ ] **Step 1: Define TypeScript contracts in `frontend/types/ai-agent.ts`**
- [ ] **Step 2: Create Next.js BFF proxy routes in `frontend/app/api/ai/agent/**`**
- [ ] **Step 3: Build `AgentTaskTimeline`, `AgentApprovalCard`, and `ProactiveInsightsFeed` components**
- [ ] **Step 4: Build unified `AgentConsole` and mount in `/chatbot` and `/staff/chatbot`**
- [ ] **Step 5: Verify frontend types with `npx tsc --noEmit`**

---

### Task 9: Comprehensive Automated Tests & Verification

**Files:**
- Create: `backend/src/test/java/com/example/shop/modules/ai/agent/DynamicAgentToolRegistryTest.java`
- Create: `backend/src/test/java/com/example/shop/modules/ai/agent/AgentTaskServiceTest.java`
- Create: `backend/src/test/java/com/example/shop/modules/ai/agent/ProactiveIntelligenceServiceTest.java`
- Create: `backend/src/test/java/com/example/shop/modules/ai/agent/AiAgentControllerTest.java`

- [ ] **Step 1: Write unit and integration tests covering multi-step planning, tool authorization, approval checkpoints, and proactive deduplication**
- [ ] **Step 2: Run backend tests using `mvn -Dtest=*Agent* test`**
- [ ] **Step 3: Run frontend typecheck and build validation**
- [ ] **Step 4: Check git status, git diff, and verify all invariants are preserved**
