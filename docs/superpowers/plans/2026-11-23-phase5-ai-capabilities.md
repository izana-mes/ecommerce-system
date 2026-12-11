# Phase 5: Advanced AI Capabilities & Intelligent Business Automation — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Extend the Autonomous AI Commerce Platform with context-awareness, automation rules, 10 new business tools, enhanced proactive intelligence, and deep frontend integration across all five user roles.

**Architecture:** Context is injected via a new `AgentContext` record extending existing DTOs; automation rules are a new Flyway V64 schema + service + controller; new tools are `@Component` classes following the existing inner-anonymous-class pattern registered through `DynamicAgentToolRegistry`; frontend receives new props and components without breaking existing behavior.

**Tech Stack:** Java 21, Spring Boot 3.2.3, Flyway, JPA, Next.js 16 App Router, React 19, TypeScript 5. Maven compile flags: `-Dcheckstyle.skip=true -Dspotbugs.skip=true`.

**Spec:** This plan + context summary in conversation a350cd2c-1312-4f98-a1de-05a8e2890b00.

## Global Constraints

- Never modify Flyway V1–V63; new schema goes in V64 only.
- Never trust client-provided entity IDs for ownership checks.
- Never rebuild existing 33 tools — only add new ones.
- Maven flags: `-Dcheckstyle.skip=true -Dspotbugs.skip=true` on every compile/test run.
- Financial/irreversible operations continue requiring HMAC-signed approval.
- Preserve all pre-existing uncommitted changes (M files in git status).
- No new external AI frameworks or paid models.

## Review Focus

- AgentContext from client: backend must never use client-supplied entityId as an authorization boundary — only for prompt enrichment.
- Automation rule execution: a rule that passes natural-language goal to AgentTaskService must still enforce the rule-owner's role permissions via existing tool auth.
- Context injection XSS: `entityName` from client is injected into AI prompts; must be truncated/sanitized before inclusion.
- Automation rule concurrency: scheduler must skip a rule already executing; use `is_enabled` guard and update `last_run_at` before task creation.
- ProductReviewSummaryDto null safety: `getReviews()` may return null for new products; null-safe in summarize tool.

---

### Task 1: AgentContext — Backend DTO + Planner/Assistant Injection

**Files:**
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/dto/AgentContext.java`
- Modify: `backend/src/main/java/com/example/shop/modules/ai/agent/dto/CreateTaskRequest.java`
- Modify: `backend/src/main/java/com/example/shop/modules/ai/dto/AiChatRequest.java`
- Modify: `backend/src/main/java/com/example/shop/modules/ai/agent/planner/AgentPlannerService.java`
- Modify: `backend/src/main/java/com/example/shop/modules/ai/service/AiAssistantService.java`

**Interfaces:**
- Produces: `AgentContext(String currentPage, String entityType, String entityId, String entityName, Map<String,String> extra)` — Java record, all fields nullable
- `CreateTaskRequest` gains optional `AgentContext context` field
- `AgentPlannerService.createPlan(String goal, User user, AgentContext ctx)` — ctx may be null
- `AiAssistantService.ask(AiChatRequest, User)` — reads `request.context()` to enrich system prompt

- [ ] **Step 1: Create `AgentContext.java`**

```java
package com.example.shop.modules.ai.agent.dto;
import java.util.Map;
public record AgentContext(
    String currentPage,
    String entityType,
    String entityId,
    String entityName,
    Map<String, String> extra
) {}
```

- [ ] **Step 2: Extend `CreateTaskRequest` to add `AgentContext context`**

Replace the single-field record with:
```java
public record CreateTaskRequest(
    @NotBlank @Size(max = 2000) String goal,
    AgentContext context
) {}
```

- [ ] **Step 3: Extend `AiChatRequest` to add `AgentContext context`**

```java
public record AiChatRequest(
    @NotBlank @Size(max = 2000) String message,
    @Size(max = 80) String productId,
    @Size(max = 80) String conversationId,
    AgentContext context
) {}
```

- [ ] **Step 4: Update `AgentPlannerService.createPlan` signature**

Change signature to `public PlanDraft createPlan(String goal, User user, AgentContext ctx)`.

In `generatePlanWithModel`, append to `prompt` before the JSON structure block:
```
if ctx != null:
  "Current user context: page=" + ctx.currentPage() + ", viewing " + ctx.entityType() + " '" + sanitize(ctx.entityName()) + "' (id=" + ctx.entityId() + "). Use this context to inform tool arguments where applicable.\n"
```

Add private `sanitize(String s)` that returns `s == null ? "" : s.replaceAll("[\\n\\r\"]", " ").substring(0, Math.min(s.length(), 120))`.

- [ ] **Step 5: Update all `createPlan` call sites in `AgentTaskService`**

Pass `request.context()` from `CreateTaskRequest`. Grep: `plannerService.createPlan(` and add the third argument.

- [ ] **Step 6: Update `AiAssistantService.ask` to inject context**

After building `systemBuilder` and before `conversationService.append`, if `request.context() != null`:
```java
AgentContext ctx = request.context();
if (ctx != null && ctx.currentPage() != null) {
    systemBuilder.append("\n\n[USER CONTEXT]: Currently on page '")
        .append(sanitize(ctx.currentPage())).append("'");
    if (ctx.entityType() != null)
        systemBuilder.append(", viewing ").append(ctx.entityType())
            .append(" '").append(sanitize(ctx.entityName())).append("'");
    systemBuilder.append(".");
}
```

Add `private static String sanitize(String s)` same impl as planner.

- [ ] **Step 7: Compile backend**

```bash
cd /home/izana/ecommerce-system/backend && mvn compile -Dcheckstyle.skip=true -Dspotbugs.skip=true -q
```
Expected: BUILD SUCCESS

---

### Task 2: Flyway V64 + Automation Rule Entities, Repository, Service, Controller

**Files:**
- Create: `backend/src/main/resources/db/migration/V64__ai_automation_rules.sql`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/AiAutomationRule.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/AiAutomationExecution.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/entity/AutomationTriggerType.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/repository/AiAutomationRuleRepository.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/repository/AiAutomationExecutionRepository.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/automation/AutomationRuleService.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/automation/AutomationRuleController.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/automation/dto/AutomationRuleDto.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/automation/dto/CreateAutomationRuleRequest.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/automation/dto/AutomationExecutionDto.java`

**Interfaces:**
- Produces: `AutomationRuleService.createRule(CreateAutomationRuleRequest, User)`, `listRules(User, Pageable)`, `enableRule(UUID, User)`, `disableRule(UUID, User)`, `deleteRule(UUID, User)`, `listExecutions(UUID, User, Pageable)`, `runScheduledRules()`
- `AutomationRuleController` at `/api/ai/agent/automations`

- [ ] **Step 1: Create `V64__ai_automation_rules.sql`**

```sql
CREATE TABLE ai_automation_rules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    trigger_type VARCHAR(32) NOT NULL,
    trigger_config JSONB,
    action_goal TEXT NOT NULL,
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    last_run_at TIMESTAMP,
    next_run_at TIMESTAMP,
    run_count BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE TABLE ai_automation_executions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    rule_id UUID NOT NULL REFERENCES ai_automation_rules(id) ON DELETE CASCADE,
    triggered_at TIMESTAMP NOT NULL DEFAULT NOW(),
    status VARCHAR(32) NOT NULL,
    task_id UUID,
    result_summary TEXT
);

CREATE INDEX idx_automation_rules_user ON ai_automation_rules(user_id);
CREATE INDEX idx_automation_rules_enabled ON ai_automation_rules(is_enabled, next_run_at);
CREATE INDEX idx_automation_executions_rule ON ai_automation_executions(rule_id, triggered_at DESC);
```

- [ ] **Step 2: Create `AutomationTriggerType.java`**

```java
package com.example.shop.modules.ai.agent.entity;
public enum AutomationTriggerType { SCHEDULE, MANUAL }
```

- [ ] **Step 3: Create `AiAutomationRule.java`** — JPA entity mapping `ai_automation_rules`, fields: id UUID, user (ManyToOne User), name, description, triggerType (Enum), triggerConfig (String/TEXT jsonb stored as String), actionGoal, isEnabled boolean, lastRunAt, nextRunAt, runCount long, createdAt, updatedAt. Use `@Builder`, `@Getter`, `@Setter`, `@NoArgsConstructor`, `@AllArgsConstructor`.

- [ ] **Step 4: Create `AiAutomationExecution.java`** — JPA entity mapping `ai_automation_executions`, fields: id UUID, rule (ManyToOne AiAutomationRule), triggeredAt, status String, taskId UUID nullable, resultSummary String.

- [ ] **Step 5: Create repositories**

```java
// AiAutomationRuleRepository
Page<AiAutomationRule> findByUserOrderByCreatedAtDesc(User user, Pageable p);
List<AiAutomationRule> findByIsEnabledTrueAndTriggerType(AutomationTriggerType t);
Optional<AiAutomationRule> findByIdAndUser(UUID id, User user);

// AiAutomationExecutionRepository
Page<AiAutomationExecution> findByRuleOrderByTriggeredAtDesc(AiAutomationRule rule, Pageable p);
```

- [ ] **Step 6: Create DTOs**

`AutomationRuleDto` — record with fields: id, name, description, triggerType, actionGoal, isEnabled, lastRunAt, runCount, createdAt.

`CreateAutomationRuleRequest` — record with: `@NotBlank @Size(max=200) String name`, `String description`, `AutomationTriggerType triggerType`, `String triggerConfig`, `@NotBlank @Size(max=1000) String actionGoal`.

`AutomationExecutionDto` — record with: id, ruleId, triggeredAt, status, taskId, resultSummary.

- [ ] **Step 7: Create `AutomationRuleService.java`**

`@Service`, `@Transactional`. Inject: `AiAutomationRuleRepository`, `AiAutomationExecutionRepository`, `AgentTaskService`.

Methods:
- `createRule(CreateAutomationRuleRequest req, User user)` → saves entity, returns `AutomationRuleDto`
- `listRules(User user, Pageable p)` → `Page<AutomationRuleDto>`
- `getRule(UUID id, User user)` → `AutomationRuleDto` (throws if not owner)
- `enableRule(UUID id, User user)` → sets `isEnabled=true`, saves
- `disableRule(UUID id, User user)` → sets `isEnabled=false`, saves
- `deleteRule(UUID id, User user)` → ownership check, delete
- `listExecutions(UUID ruleId, User user, Pageable p)` → `Page<AutomationExecutionDto>`
- `@Scheduled(fixedRate = 60000, initialDelay = 120000) runScheduledRules()` — find `isEnabled=true, triggerType=SCHEDULE`; for each: create `AiAutomationExecution` with status=`RUNNING`, call `taskService.createAndStartTask(new CreateTaskRequest(rule.getActionGoal(), null), syntheticUser)`; update `lastRunAt = now()`, increment `runCount`. Catch all exceptions → save execution with status=`FAILED`. Note: use the rule owner `rule.getUser()` as the user for task creation to ensure correct role scoping.

- [ ] **Step 8: Create `AutomationRuleController.java`**

```
@RestController @RequestMapping("/api/ai/agent/automations")
POST /            → createRule
GET /             → listRules (Pageable)
GET /{id}         → getRule
PUT /{id}/enable  → enableRule
PUT /{id}/disable → disableRule
DELETE /{id}      → deleteRule
GET /{id}/executions → listExecutions (Pageable)
```

All endpoints require `@AuthenticationPrincipal User user` and return 401 if null.

- [ ] **Step 9: Compile backend**

```bash
cd /home/izana/ecommerce-system/backend && mvn compile -Dcheckstyle.skip=true -Dspotbugs.skip=true -q
```
Expected: BUILD SUCCESS

---

### Task 3: 10 New Business Tools

**Files:**
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/impl/AdvancedShoppingTools.java`
- Create: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/impl/BusinessIntelligenceTools.java`
- Modify: `backend/src/main/java/com/example/shop/modules/ai/agent/tool/DynamicAgentToolRegistry.java`

**Interfaces:**
- Consumes: `ProductService`, `ProductReviewService`, `SellerDashboardService`, `ResaleService`, `DynamicAgentToolRegistry.resolveRole(user)`
- Produces: 10 new AgentTool instances registered in `DynamicAgentToolRegistry.init()`

New tools:

| # | name | description | roles | risk |
|---|------|-------------|-------|------|
| 1 | `compare_products` | Compare two or more products by id; returns structured side-by-side comparison of name, price, stock, category, description | USER/CUSTOMER | LOW |
| 2 | `summarize_product_reviews` | Summarize reviews for a product: average rating, review count, top positive/negative themes | USER/CUSTOMER | LOW |
| 3 | `find_similar_products` | Find products in the same category and similar price range as a given productId | USER/CUSTOMER | LOW |
| 4 | `suggest_outfit_combination` | Given a productId (clothing/apparel), suggest complementary items from catalog | USER/CUSTOMER | LOW |
| 5 | `analyze_seller_performance` | Deep analysis of seller dashboard: revenue trend, top products, cancellation rate, inventory health for configurable days | SELLER | LOW |
| 6 | `plan_inventory_replenishment` | Compare low-stock owned products to available supplier offers and produce a replenishment proposal | SELLER | LOW |
| 7 | `compare_supplier_offers` | Compare two or more supplier catalog offers by supplierProductId for price, MOQ, terms | SELLER/SUPPLIER | LOW |
| 8 | `explain_insight` | Given an insight summary and evidence (from proactive feed), explain in plain language why this matters and what to do | ALL | LOW |
| 9 | `get_platform_health_summary` | Stale pending orders (>24h), pending moderation count, low-stock catalog items, overdue deliveries snapshot | ADMIN/EMPLOYEE/STAFF | LOW |
| 10 | `get_order_summary` | Fetch a customer's own recent order history with shipment status, role-scoped | USER/CUSTOMER/SELLER/ADMIN | LOW |

**Implementation notes:**

- `compare_products`: input `{"productIds": ["id1", "id2"]}`. For each id call `productService.getActiveProducts(500)` and filter, OR call `productService.getProductForViewer(id, user)` per id. Return list of maps `{id, name, price, stock, category}`.
- `summarize_product_reviews`: input `{"productId": "..."}`. Call `reviewService.getReviews(productId, 50, user)`. Return `{averageRating, reviewCount, topPhrases: []}` — topPhrases extracted deterministically by counting words in review text (stop-word filtered top 5 words).
- `find_similar_products`: input `{"productId": "...", "maxResults": 5}`. Get product details, then `productService.searchProducts(category)` and filter out same id, sort by price proximity, return top N.
- `suggest_outfit_combination`: input `{"productId": "..."}`. Get product category. Search complementary categories (`Map.of("tops","bottoms","shoes")` etc). Return up to 3 suggestions.
- `analyze_seller_performance`: input `{"days": 30}`. Calls `sellerDashboardService.getDashboard(user.getId(), days, 10)`. Returns structured analysis.
- `plan_inventory_replenishment`: input `{}`. Gets dashboard low-stock products, calls `resaleService.browseSupplierCatalog(null, null, lowStockProductName, null, null, user, PageRequest.of(0,5))` for each. Returns proposal list.
- `compare_supplier_offers`: input `{"keywords": ["keyword1", "keyword2"]}`. Calls `resaleService.browseSupplierCatalog(null, null, kw, null, null, user, PageRequest.of(0,3))` per keyword. Returns comparison.
- `explain_insight`: input `{"title": "...", "summary": "...", "evidence": "..."}`. Returns a formatted explanation string using template: `"Why this matters: {summary}. Supporting evidence: {evidence}. Recommended action: review and decide."`.
- `get_platform_health_summary`: input `{}`. Calls `productService.getInventoryHealth(10)`, `orderService.getFulfillmentQueue(user, 100)` and counts pending > 24h. Returns summary map.
- `get_order_summary`: input `{"limit": 10}`. Calls `orderService.getMyOrders(user, limit)`. Returns simplified list.

**DynamicAgentToolRegistry changes:**
- Add `private final AdvancedShoppingTools advancedShoppingTools;` and `private final BusinessIntelligenceTools businessIntelligenceTools;`
- In `init()`: add `registerAll(advancedShoppingTools.createTools()); registerAll(businessIntelligenceTools.createTools());`

- [ ] **Step 1: Create `AdvancedShoppingTools.java`** as `@Component` with `@RequiredArgsConstructor`. Inject `ProductService`, `ProductReviewService`. Implement `public List<AgentTool> createTools()` returning anonymous `AgentTool` implementations for tools 1–4, 10 (compare_products, summarize_product_reviews, find_similar_products, suggest_outfit_combination, get_order_summary). Also inject `OrderService` for get_order_summary.

- [ ] **Step 2: Create `BusinessIntelligenceTools.java`** as `@Component`. Inject `SellerDashboardService`, `ResaleService`, `ProductService`, `OrderService`. Implement tools 5–9.

For tool 6 (`plan_inventory_replenishment`): inject `SellerDashboardService`. Get dashboard (30 days), extract `lowStockCount`. Get products via `productService.listProductsOwnedBySeller(user.getId())` and filter `stockQuantity < 10`. For each low-stock product search supplier offers. Return proposal.

- [ ] **Step 3: Modify `DynamicAgentToolRegistry`** — add the two new `@Component` dependencies and registration calls.

- [ ] **Step 4: Compile backend**

```bash
cd /home/izana/ecommerce-system/backend && mvn compile -Dcheckstyle.skip=true -Dspotbugs.skip=true -q
```
Expected: BUILD SUCCESS, tool count in log increases to 43.

---

### Task 4: Enhanced Proactive Intelligence

**Files:**
- Modify: `backend/src/main/java/com/example/shop/modules/ai/agent/proactive/dto/ProactiveInsightDto.java`
- Modify: `backend/src/main/java/com/example/shop/modules/ai/agent/proactive/ProactiveIntelligenceService.java`
- Modify: `backend/src/main/java/com/example/shop/modules/ai/agent/controller/AiAgentController.java`

**Interfaces:**
- Produces: `POST /api/ai/agent/insights/{id}/explain` → `{"explanation": "..."}` using explain_insight tool logic inline

- [ ] **Step 1: Extend `ProactiveInsightDto`** — add fields: `String explanation` (nullable, computed on explain request). Keep existing fields unchanged.

- [ ] **Step 2: Add `explainInsight(UUID insightId, User user)` to `ProactiveIntelligenceService`**

Returns `Map<String, String>` with key `"explanation"`. Fetches insight by id, ownership check (target_user_id == user.id OR targetUser is null for role-based). Builds explanation: `"This insight was detected because: " + insight.getSummary() + " Evidence: " + insight.getEvidence() + " Recommended: " + insight.getSuggestedAction()`.

- [ ] **Step 3: Add `POST /api/ai/agent/insights/{id}/explain` to `AiAgentController`**

```java
@PostMapping("/insights/{id}/explain")
public ResponseEntity<?> explainInsight(@PathVariable UUID id, @AuthenticationPrincipal User user) { ... }
```

- [ ] **Step 4: Compile backend**

```bash
cd /home/izana/ecommerce-system/backend && mvn compile -Dcheckstyle.skip=true -Dspotbugs.skip=true -q
```

---

### Task 5: Frontend Integration

**Files:**
- Modify: `frontend/types/ai-agent.ts`
- Modify: `frontend/components/ai/AgentConsole.tsx`
- Create: `frontend/components/ai/AutomationRuleManager.tsx`
- Create: `frontend/app/api/ai/agent/automations/[[...path]]/route.ts`
- Modify: `frontend/components/ai/ProactiveInsightsFeed.tsx` (add Explain button)
- Modify: `frontend/app/seller/dashboard/page.tsx` (add AgentConsole with seller context)

**Interfaces:**
- Consumes: `AgentContext`, `AutomationRuleDto`, `AutomationExecutionDto`, `CreateAutomationRuleRequest` from types
- Produces: `AgentConsole` accepts optional `context?: AgentContextProps` prop; `AutomationRuleManager` is standalone component

- [ ] **Step 1: Extend `frontend/types/ai-agent.ts`**

Add at end of file:
```typescript
export interface AgentContextProps {
  currentPage?: string;
  entityType?: string;
  entityId?: string;
  entityName?: string;
  extra?: Record<string, string>;
}

export interface AutomationRuleDto {
  id: string;
  name: string;
  description?: string;
  triggerType: "SCHEDULE" | "MANUAL";
  actionGoal: string;
  isEnabled: boolean;
  lastRunAt?: string;
  runCount: number;
  createdAt: string;
}

export interface AutomationExecutionDto {
  id: string;
  ruleId: string;
  triggeredAt: string;
  status: string;
  taskId?: string;
  resultSummary?: string;
}

export interface CreateAutomationRuleRequest {
  name: string;
  description?: string;
  triggerType: "SCHEDULE" | "MANUAL";
  triggerConfig?: string;
  actionGoal: string;
}
```

- [ ] **Step 2: Extend `AgentConsole.tsx` Props interface**

Add `context?: AgentContextProps` to `Props`. When calling `POST /api/ai/agent/tasks`, include `context` in body: `JSON.stringify({ goal: taskGoal.trim(), context: context ?? null })`.

- [ ] **Step 3: Create `frontend/app/api/ai/agent/automations/[[...path]]/route.ts`**

BFF proxy following the same pattern as `frontend/app/api/ai/agent/[[...path]]/route.ts`. Forward all methods to backend at `INTERNAL_BACKEND_URL/api/ai/agent/automations/[path]`. Forward cookies for auth.

- [ ] **Step 4: Create `AutomationRuleManager.tsx`**

`"use client"` component. State: `rules: AutomationRuleDto[]`, `loading: boolean`, `showCreate: boolean`, `form: {name, actionGoal, triggerType, description}`.

Renders:
- List of rules with name, triggerType badge, isEnabled toggle (PUT enable/disable), delete button, runCount.
- "New Rule" button opens create form.
- Create form: name input, actionGoal textarea (placeholder "Describe what the AI should do automatically..."), triggerType select (SCHEDULE/MANUAL), description textarea. Submit → POST `/api/ai/agent/automations`.
- For MANUAL rules: "Run Now" button → creates agent task with the actionGoal.

Use existing Tailwind CSS classes (no new component libraries).

- [ ] **Step 5: Modify `ProactiveInsightsFeed.tsx`**

Add "Explain" button to each insight card. On click: `POST /api/ai/agent/insights/{id}/explain` → show explanation in a collapsed/expanded section below the insight summary.

- [ ] **Step 6: Modify `frontend/app/seller/dashboard/page.tsx`**

Add `<AgentConsole role="SELLER" context={{ currentPage: "/seller/dashboard", entityType: "seller-dashboard" }} />` below the existing dashboard content. Import `AgentConsole` and `AgentContextProps`.

- [ ] **Step 7: TypeScript check**

```bash
cd /home/izana/ecommerce-system/frontend && npx tsc --noEmit
```
Expected: Exit 0

---

### Task 6: Tests

**Files:**
- Create: `backend/src/test/java/com/example/shop/modules/ai/agent/AutomationRuleServiceTest.java`
- Create: `backend/src/test/java/com/example/shop/modules/ai/agent/AdvancedShoppingToolsTest.java`
- Existing: re-run all 54 existing tests

**Interfaces:**
- Consumes: `AutomationRuleService`, `AdvancedShoppingTools`, mocked repositories and services

- [ ] **Step 1: Create `AutomationRuleServiceTest.java`**

JUnit 5 + Mockito. Mock `AiAutomationRuleRepository`, `AiAutomationExecutionRepository`, `AgentTaskService`.

Tests:
- `createRule_savesAndReturnsDto` — verify repo.save called, dto id not null
- `listRules_returnsUserRules` — mock repo returns page, verify mapped correctly
- `enableRule_setsEnabledTrue` — mock findByIdAndUser, verify setEnabled(true) + save
- `disableRule_setsEnabledFalse` — same pattern
- `deleteRule_throwsIfNotOwner` — mock returns empty → IllegalArgumentException
- `deleteRule_deletesIfOwner` — verify repo.delete called

- [ ] **Step 2: Create `AdvancedShoppingToolsTest.java`**

Mock `ProductService`, `ProductReviewService`, `OrderService`.

Tests:
- `compareProducts_returnsBothProducts` — mock `getProductForViewer` for 2 ids, verify result list size 2
- `summarizeReviews_returnsAverageRating` — mock `getReviews` returns `ProductReviewSummaryDto.builder().averageRating(4.2).reviewCount(10).build()`, verify output contains "4.2"
- `findSimilarProducts_excludesSourceProduct` — mock searchProducts returns list including source product id, verify source not in result
- `compareProducts_emptyInput_returnsFailure` — empty productIds → ToolExecutionResult.failure

- [ ] **Step 3: Run all AI agent tests**

```bash
cd /home/izana/ecommerce-system/backend && mvn test \
  -Dtest=AgentTaskServiceTest,AiAgentApprovalSecurityTest,AiAgentAutonomousReasoningTest,AiAgentEvaluationFrameworkTest,DynamicAgentToolRegistryTest,ProactiveIntelligenceServiceTest,AiRagServiceTest,AiToolRegistryTest,AutomationRuleServiceTest,AdvancedShoppingToolsTest \
  -Dcheckstyle.skip=true -Dspotbugs.skip=true
```
Expected: All pass, 0 failures.

- [ ] **Step 4: Run full backend test suite**

```bash
cd /home/izana/ecommerce-system/backend && mvn test -Dcheckstyle.skip=true -Dspotbugs.skip=true
```
Expected: BUILD SUCCESS, 0 failures, 0 errors.

---

## Execution Order

Tasks B and C can be implemented in parallel (independent files). Task A must compile before Task B's `AutomationRuleService` calls `AgentTaskService.createAndStartTask(CreateTaskRequest, ...)` with the updated DTO. Task D depends on A. Task E depends on A (for AgentContextProps type). Task F depends on B and C.

**Recommended order:**
1. Task A (context system) → compiles first
2. Tasks B + C in parallel (B: automation rules; C: new tools)
3. Task D (enhanced proactive)
4. Task E (frontend)
5. Task F (tests + verification)
