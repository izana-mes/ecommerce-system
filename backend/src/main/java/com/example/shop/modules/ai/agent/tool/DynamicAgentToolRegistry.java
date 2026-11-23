package com.example.shop.modules.ai.agent.tool;

import com.example.shop.modules.ai.agent.tool.impl.*;
import com.example.shop.modules.user.entity.User;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
@Slf4j
public class DynamicAgentToolRegistry {

    private final CustomerShoppingTools customerShoppingTools;
    private final SellerManagementTools sellerManagementTools;
    private final SupplierManagementTools supplierManagementTools;
    private final ShipperManagementTools shipperManagementTools;
    private final AdminManagementTools adminManagementTools;
    private final AdvancedShoppingTools advancedShoppingTools;
    private final BusinessIntelligenceTools businessIntelligenceTools;

    private final Map<String, AgentTool> toolsByName = new ConcurrentHashMap<>();

    public DynamicAgentToolRegistry(CustomerShoppingTools customerShoppingTools,
                                   SellerManagementTools sellerManagementTools,
                                   SupplierManagementTools supplierManagementTools,
                                   ShipperManagementTools shipperManagementTools,
                                   AdminManagementTools adminManagementTools) {
        this(customerShoppingTools, sellerManagementTools, supplierManagementTools, shipperManagementTools, adminManagementTools, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public DynamicAgentToolRegistry(CustomerShoppingTools customerShoppingTools,
                                   SellerManagementTools sellerManagementTools,
                                   SupplierManagementTools supplierManagementTools,
                                   ShipperManagementTools shipperManagementTools,
                                   AdminManagementTools adminManagementTools,
                                   AdvancedShoppingTools advancedShoppingTools,
                                   BusinessIntelligenceTools businessIntelligenceTools) {
        this.customerShoppingTools = customerShoppingTools;
        this.sellerManagementTools = sellerManagementTools;
        this.supplierManagementTools = supplierManagementTools;
        this.shipperManagementTools = shipperManagementTools;
        this.adminManagementTools = adminManagementTools;
        this.advancedShoppingTools = advancedShoppingTools;
        this.businessIntelligenceTools = businessIntelligenceTools;
    }

    @PostConstruct
    public void init() {
        if (customerShoppingTools != null) registerAll(customerShoppingTools.createTools());
        if (sellerManagementTools != null) registerAll(sellerManagementTools.createTools());
        if (supplierManagementTools != null) registerAll(supplierManagementTools.createTools());
        if (shipperManagementTools != null) registerAll(shipperManagementTools.createTools());
        if (adminManagementTools != null) registerAll(adminManagementTools.createTools());
        if (advancedShoppingTools != null) registerAll(advancedShoppingTools.createTools());
        if (businessIntelligenceTools != null) registerAll(businessIntelligenceTools.createTools());
        log.info("DynamicAgentToolRegistry initialized with {} tools.", toolsByName.size());
    }

    public void register(AgentTool tool) {
        toolsByName.put(tool.name(), tool);
    }

    public void registerAll(List<AgentTool> tools) {
        for (AgentTool tool : tools) {
            register(tool);
        }
    }

    public Optional<AgentTool> getTool(String name) {
        return Optional.ofNullable(toolsByName.get(name));
    }

    public List<AgentTool> getAvailableTools(User user) {
        String role = resolveRole(user);
        return toolsByName.values().stream()
                .filter(t -> isRoleAllowed(t, role))
                .toList();
    }

    public boolean isAlreadyEffected(String toolName, Map<String, Object> input, User user) {
        AgentTool tool = toolsByName.get(toolName);
        if (tool == null) return false;
        try {
            return tool.isAlreadyEffected(input, user);
        } catch (Exception e) {
            log.warn("Error checking isAlreadyEffected for tool={}: {}", toolName, e.getMessage());
            return false;
        }
    }

    public ToolExecutionResult execute(String toolName, Map<String, Object> input, User user) {
        AgentTool tool = toolsByName.get(toolName);
        if (tool == null) {
            return ToolExecutionResult.failure("Unknown capability or tool: " + toolName);
        }

        String role = resolveRole(user);
        if (!isRoleAllowed(tool, role)) {
            throw new AccessDeniedException("Role '" + role + "' is not authorized to execute tool '" + toolName + "'.");
        }

        Map<String, Object> safeInput = input != null ? new HashMap<>(input) : new HashMap<>();

        // Validate schema: required properties, unresolved dynamic bindings, type checks, injection defense
        Map<String, Object> schema = tool.inputSchema();
        if (schema != null) {
            Object reqObj = schema.get("required");
            if (reqObj instanceof Collection<?> reqList) {
                for (Object item : reqList) {
                    String field = String.valueOf(item);
                    Object val = safeInput.get(field);
                    if (val == null || "null".equalsIgnoreCase(String.valueOf(val).trim()) || String.valueOf(val).isBlank()) {
                        return ToolExecutionResult.failure("Input validation failed: required parameter '" + field + "' is missing or unresolvable for tool '" + toolName + "'.");
                    }
                    String strVal = String.valueOf(val).trim();
                    if (strVal.startsWith("{{") && strVal.endsWith("}}")) {
                        return ToolExecutionResult.failure("Input validation failed: parameter '" + field + "' contains unresolved placeholder '" + strVal + "'.");
                    }
                    if ("auto".equalsIgnoreCase(strVal)) {
                        return ToolExecutionResult.failure("Input validation failed: parameter '" + field + "' contains unresolved 'auto' binding.");
                    }
                }
            }

            Object propsObj = schema.get("properties");
            if (propsObj instanceof Map<?, ?> propsMap) {
                for (Map.Entry<?, ?> entry : propsMap.entrySet()) {
                    String field = String.valueOf(entry.getKey());
                    Object propDef = entry.getValue();
                    if (propDef instanceof Map<?, ?> defMap && safeInput.containsKey(field)) {
                        Object val = safeInput.get(field);
                        if (val != null && !"null".equalsIgnoreCase(String.valueOf(val).trim())) {
                            String expectedType = String.valueOf(defMap.get("type"));
                            if ("number".equalsIgnoreCase(expectedType) || "integer".equalsIgnoreCase(expectedType)) {
                                if (!(val instanceof Number)) {
                                    try {
                                        Double.parseDouble(String.valueOf(val));
                                    } catch (NumberFormatException e) {
                                        return ToolExecutionResult.failure("Input validation failed: parameter '" + field + "' must be a valid number, got: " + val);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        for (Map.Entry<String, Object> entry : safeInput.entrySet()) {
            if (entry.getValue() instanceof String strVal) {
                if (strVal.contains("\0")) {
                    return ToolExecutionResult.failure("Input validation failed: null byte detected in parameter '" + entry.getKey() + "'.");
                }
            }
        }

        try {
            return tool.execute(safeInput, user);
        } catch (AccessDeniedException e) {
            throw e;
        } catch (Exception e) {
            log.error("Tool execution error in tool={}: {}", toolName, e.getMessage(), e);
            return ToolExecutionResult.failure("Execution failed in tool " + toolName + ": " + e.getMessage());
        }
    }

    public static String resolveRole(User user) {
        if (user == null) return "CUSTOMER";
        Set<String> authorities = user.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .collect(Collectors.toSet());

        if (authorities.contains("ROLE_ADMIN")) return "ADMIN";
        if (authorities.contains("ROLE_SUPPLIER")) return "SUPPLIER";
        if (authorities.contains("ROLE_SELLER")) return "SELLER";
        if (authorities.contains("ROLE_SHIPPER")) return "SHIPPER";
        if (authorities.contains("ROLE_EMPLOYEE")) return "EMPLOYEE";
        return "CUSTOMER";
    }

    public static boolean isRoleAllowed(AgentTool tool, String role) {
        if (tool.allowedRoles().contains(role)) return true;
        if ("CUSTOMER".equals(role) && tool.allowedRoles().contains("USER")) return true;
        return false;
    }
}
