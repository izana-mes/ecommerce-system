export interface StepDetailDto {
  id: string;
  stepIndex: number;
  description: string;
  toolName: string;
  status: "PENDING" | "EXECUTING" | "COMPLETED" | "FAILED" | "SKIPPED" | "REQUIRES_RECONCILIATION";
  requiresApproval: boolean;
  approvalStatus: "NONE" | "PENDING" | "APPROVED" | "REJECTED" | "EXPIRED";
  outputData?: string;
  errorMessage?: string;
}

export interface ApprovalDetailDto {
  id: string;
  taskId: string;
  stepId: string;
  actionType: string;
  actionSummary: string;
  impactLevel: "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";
  status: "PENDING" | "APPROVED" | "REJECTED" | "EXPIRED";
  token: string;
  expiresAt: string;
}

export interface TaskDetailDto {
  id: string;
  role: string;
  title: string;
  goal: string;
  status: "TASK_CREATED" | "TASK_ANALYZING" | "PLAN_READY" | "EXECUTING" | "WAITING_FOR_CONFIRMATION" | "VERIFYING" | "COMPLETED" | "PARTIALLY_COMPLETED" | "FAILED" | "CANCELLED";
  currentStepIndex: number;
  resultSummary?: string;
  steps: StepDetailDto[];
  pendingApprovals: ApprovalDetailDto[];
  createdAt: string;
  completedAt?: string;
}

export interface ProactiveInsightDto {
  id: string;
  targetRole: string;
  category: string;
  title: string;
  summary: string;
  evidence?: string;
  suggestedAction?: string;
  suggestedGoal?: string;
  priority: "LOW" | "MEDIUM" | "HIGH" | "URGENT";
  status: "ACTIVE" | "DISMISSED" | "SNOOZED" | "RESOLVED";
  createdAt: string;
  explanation?: string;
}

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

