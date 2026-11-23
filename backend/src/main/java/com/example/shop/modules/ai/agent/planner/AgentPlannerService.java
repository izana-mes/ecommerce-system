package com.example.shop.modules.ai.agent.planner;

import com.example.shop.modules.ai.agent.dto.AgentContext;
import com.example.shop.modules.ai.agent.tool.AgentTool;
import com.example.shop.modules.ai.agent.tool.DynamicAgentToolRegistry;
import com.example.shop.modules.ai.agent.tool.ToolRisk;
import com.example.shop.modules.ai.provider.*;
import com.example.shop.modules.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class AgentPlannerService {

    private final DynamicAgentToolRegistry toolRegistry;
    private final GeminiAiProvider gemini;
    private final GroqAiProvider groq;
    private final ObjectMapper mapper;

    @Value("${application.ai.primary-provider:${CHATBOT_AI_PRIMARY_PROVIDER:groq}}")
    private String primaryProvider;

    @Value("${application.ai.fallback-provider:${CHATBOT_AI_FALLBACK_PROVIDER:gemini}}")
    private String fallbackProvider;

    public PlanDraft createPlan(String goal, User user) {
        return createPlan(goal, user, null);
    }

    public PlanDraft createPlan(String goal, User user, AgentContext ctx) {
        String role = DynamicAgentToolRegistry.resolveRole(user);
        List<AgentTool> availableTools = toolRegistry.getAvailableTools(user);

        try {
            return generatePlanWithModel(goal, role, availableTools, user, ctx);
        } catch (Exception e) {
            log.warn("AI Model planning failed ({}), falling back to deterministic planning engine", e.getMessage());
            return generateDeterministicPlan(goal, role, availableTools);
        }
    }

    private PlanDraft generatePlanWithModel(String goal, String role, List<AgentTool> tools, User user, AgentContext ctx) {
        StringBuilder toolList = new StringBuilder();
        for (AgentTool t : tools) {
            toolList.append(String.format("- `%s`: %s (Risk: %s, Schema: %s)\n",
                    t.name(), t.description(), t.risk().name(), json(t.inputSchema())));
        }

        String contextPrompt = "";
        if (ctx != null) {
            contextPrompt = "Current user context: page=" + ctx.currentPage()
                    + ", viewing " + ctx.entityType()
                    + " '" + sanitize(ctx.entityName())
                    + "' (id=" + ctx.entityId()
                    + "). Use this context to inform tool arguments where applicable.\n";
        }

        String prompt = String.format("""
                You are the autonomous planning engine for an enterprise e-commerce platform.
                User Role: %s
                User Goal: %s

                Available Authorized Business Tools:
                %s

                Planning Rules:
                1. Order steps logically: perform reads/discoveries before mutations.
                2. If Step N depends on data discovered in earlier steps, you MUST use dynamic placeholders in toolArguments:
                   - E.g.: {"productId": "{{step1[0].productID}}"} or {"productId": "{{$prev[0].productID}}"}
                   - E.g.: {"orderId": "{{step1[0].orderId}}"} or {"orderId": "{{$prev.orderId}}"}
                3. High-impact operations (status changes, order claims, product creations, resale agreements) will require user approval before mutation.
                4. Produce an optimal multi-step plan in strictly valid JSON format.
                %s
                JSON structure:
                {
                  "title": "Concise plan title",
                  "reasoning": "Reasoning explaining why tools were selected and how dependencies resolve",
                  "steps": [
                    {
                      "stepIndex": 1,
                      "description": "Clear step description",
                      "toolName": "name_of_authorized_tool",
                      "toolArguments": {"argKey": "argValue"}
                    }
                  ]
                }
                Only use authorized tools listed above.
                Return ONLY the raw JSON object, without markdown formatting or code fences.
                """, role, goal, toolList, contextPrompt);

        String rawJson = null;
        try {
            AiProvider primary = getProvider(primaryProvider);
            AiModelResponse res = primary.chat(prompt, List.of(Map.of("role", "user", "content", goal)), List.of());
            rawJson = res.text();
        } catch (Exception e) {
            log.warn("Primary provider {} planning failed: {}", primaryProvider, e.getMessage());
            AiProvider fallback = getProvider(fallbackProvider);
            AiModelResponse res = fallback.chat(prompt, List.of(Map.of("role", "user", "content", goal)), List.of());
            rawJson = res.text();
        }

        if (rawJson == null || rawJson.isBlank()) {
            throw new IllegalStateException("Empty response from AI providers");
        }

        return parsePlanJson(rawJson, goal, tools);
    }

    private PlanDraft parsePlanJson(String raw, String goal, List<AgentTool> tools) {
        try {
            String clean = raw.trim();
            if (clean.startsWith("```json")) {
                clean = clean.substring(7);
            } else if (clean.startsWith("```")) {
                clean = clean.substring(3);
            }
            if (clean.endsWith("```")) {
                clean = clean.substring(0, clean.length() - 3);
            }
            clean = clean.trim();

            JsonNode root = mapper.readTree(clean);
            String title = root.path("title").asText("Autonomous Task Execution");
            String reasoning = root.path("reasoning").asText("Autonomous business plan generated by AI reasoning.");

            List<StepDraft> steps = new ArrayList<>();
            JsonNode stepsNode = root.path("steps");
            if (stepsNode.isArray()) {
                int index = 1;
                for (JsonNode sn : stepsNode) {
                    String desc = sn.path("description").asText("Execute step " + index);
                    String toolName = sn.path("toolName").asText("");
                    Map<String, Object> args = mapper.convertValue(sn.path("toolArguments"), Map.class);
                    if (args == null) args = Map.of();

                    Optional<AgentTool> toolOpt = toolRegistry.getTool(toolName);
                    boolean approval = toolOpt.map(AgentTool::requiresApproval).orElse(false);
                    String actionSummary = toolOpt.map(t -> t.risk() == ToolRisk.IMPORTANT_MUTATION
                            ? "Execute mutation: " + t.name() + " (" + desc + ")" : null).orElse(null);

                    if (toolOpt.isPresent()) {
                        steps.add(new StepDraft(index++, desc, toolName, args, approval, actionSummary));
                    }
                }
            }

            if (steps.isEmpty()) {
                throw new IllegalStateException("No valid tools parsed from model plan");
            }

            return new PlanDraft(title, goal, reasoning, steps);
        } catch (Exception e) {
            log.warn("Failed to parse model plan JSON: {}", e.getMessage());
            throw new IllegalArgumentException("Unparseable model plan JSON", e);
        }
    }

    public PlanDraft generateDeterministicPlan(String goal, String role, List<AgentTool> tools) {
        String lower = goal.toLowerCase();
        List<StepDraft> steps = new ArrayList<>();
        String title;
        String reasoning;

        if ("ADMIN".equals(role)) {
            title = "[Deterministic Fallback] Admin Operational Audit";
            reasoning = "Deterministic audit template executed because LLM provider was unreachable or returned unparseable plan. Inspects platform operations, inventory health, and moderation queues.";
            steps.add(new StepDraft(1, "Retrieve platform health metrics", "get_platform_metrics", Map.of(), false, null));
            steps.add(new StepDraft(2, "Inspect pending moderation queues", "get_moderation_queue", Map.of(), false, null));
            steps.add(new StepDraft(3, "Check inventory stock alerts", "get_low_stock_alerts", Map.of(), false, null));
        } else if ("SELLER".equals(role)) {
            title = "[Deterministic Fallback] Seller Store & Inventory Optimization";
            reasoning = "Deterministic seller template executed because LLM provider was unreachable. Inspects sales, allocations and searches wholesale offers.";
            steps.add(new StepDraft(1, "Check store sales & inventory overview", "get_seller_overview", Map.of(), false, null));
            steps.add(new StepDraft(2, "Inspect current supplier allocations", "get_seller_allocations", Map.of(), false, null));
            steps.add(new StepDraft(3, "Search wholesale offers for replenishment", "search_supplier_offers", Map.of("query", extractKeyword(lower)), false, null));
        } else if ("SUPPLIER".equals(role)) {
            title = "[Deterministic Fallback] Supplier Partnership & Inventory Review";
            reasoning = "Deterministic supplier template executed because LLM provider was unreachable. Reviews incoming requests and wholesale catalog.";
            steps.add(new StepDraft(1, "Review incoming seller partnership requests", "get_supplier_requests", Map.of(), false, null));
            steps.add(new StepDraft(2, "Review wholesale inventory availability", "get_supplier_inventory", Map.of(), false, null));
            steps.add(new StepDraft(3, "Check wholesale dashboard overview", "get_supplier_overview", Map.of(), false, null));
        } else if ("SHIPPER".equals(role)) {
            title = "[Deterministic Fallback] Delivery Route & Workload Overview";
            reasoning = "Deterministic delivery template executed because LLM provider was unreachable. Checks assigned shipments and SLA performance.";
            steps.add(new StepDraft(1, "Retrieve assigned delivery orders", "get_assigned_deliveries", Map.of(), false, null));
            steps.add(new StepDraft(2, "Inspect recent delivery SLA performance", "get_delivery_performance", Map.of(), false, null));
        } else {
            // CUSTOMER
            if (lower.contains("cart") || lower.contains("buy") || lower.contains("outfit") || lower.contains("dress") || lower.contains("shirt") || lower.contains("find")) {
                title = "[Deterministic Fallback] Product Discovery & Purchase Preparation";
                reasoning = "Deterministic customer shopping template executed because LLM provider was unreachable. Finds matching products, checks cart health, and prepares checkout summary.";
                String kw = extractKeyword(lower);
                steps.add(new StepDraft(1, "Search store catalog for products", "search_products", Map.of("query", kw.isBlank() ? "dress" : kw), false, null));
                steps.add(new StepDraft(2, "Inspect shopping cart", "get_my_cart", Map.of(), false, null));
                steps.add(new StepDraft(3, "Calculate checkout totals and shipping", "prepare_checkout_summary", Map.of(), false, null));
            } else if (lower.contains("order") || lower.contains("track")) {
                title = "[Deterministic Fallback] Order History & Status Review";
                reasoning = "Deterministic order tracking template executed because LLM provider was unreachable.";
                steps.add(new StepDraft(1, "Retrieve recent customer orders", "get_my_orders", Map.of(), false, null));
            } else {
                title = "[Deterministic Fallback] Catalog Discovery Assistance";
                reasoning = "Deterministic customer catalog search template executed because LLM provider was unreachable.";
                steps.add(new StepDraft(1, "Search active store catalog", "search_products", Map.of("query", extractKeyword(lower)), false, null));
                steps.add(new StepDraft(2, "Inspect customer wishlist", "get_my_wishlist", Map.of(), false, null));
            }
        }

        return new PlanDraft(title, goal, reasoning, steps);
    }

    private String extractKeyword(String text) {
        String[] words = text.replaceAll("[^a-zA-Z0-9 ]", "").split("\\s+");
        List<String> ignored = List.of("find", "help", "me", "buy", "for", "the", "a", "an", "under", "with", "my", "and", "please", "prepare");
        for (String w : words) {
            if (w.length() > 2 && !ignored.contains(w.toLowerCase())) {
                return w;
            }
        }
        return "";
    }

    private String json(Object obj) {
        try {
            return mapper.writeValueAsString(obj);
        } catch (Exception e) {
            return "{}";
        }
    }

    private AiProvider getProvider(String name) {
        return "gemini".equalsIgnoreCase(name) ? gemini : groq;
    }

    private String sanitize(String s) {
        return s == null ? "" : s.replaceAll("[\\n\\r\"]", " ").substring(0, Math.min(s.length(), 120));
    }
}
