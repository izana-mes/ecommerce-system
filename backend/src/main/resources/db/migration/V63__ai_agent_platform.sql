-- V63: Autonomous AI Agent Platform schema
-- Tables for agent tasks, execution steps, approval gating, and proactive insights

CREATE TABLE IF NOT EXISTS ai_agent_tasks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID REFERENCES users(users_id) ON DELETE SET NULL,
    role VARCHAR(32) NOT NULL,
    title VARCHAR(255) NOT NULL,
    goal TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'TASK_CREATED',
    execution_plan TEXT,
    current_step_index INTEGER NOT NULL DEFAULT 0,
    result_summary TEXT,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP WITHOUT TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_agent_tasks_user_role ON ai_agent_tasks(user_id, role);
CREATE INDEX IF NOT EXISTS idx_agent_tasks_status ON ai_agent_tasks(status);
CREATE INDEX IF NOT EXISTS idx_agent_tasks_created_at ON ai_agent_tasks(created_at DESC);

CREATE TABLE IF NOT EXISTS ai_agent_steps (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES ai_agent_tasks(id) ON DELETE CASCADE,
    step_index INTEGER NOT NULL,
    description TEXT NOT NULL,
    tool_name VARCHAR(64),
    tool_arguments TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    requires_approval BOOLEAN NOT NULL DEFAULT FALSE,
    approval_status VARCHAR(32) NOT NULL DEFAULT 'NONE',
    output_data TEXT,
    error_message TEXT,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMP WITHOUT TIME ZONE,
    CONSTRAINT uq_agent_task_step_index UNIQUE (task_id, step_index)
);

CREATE INDEX IF NOT EXISTS idx_agent_steps_task ON ai_agent_steps(task_id, step_index);

CREATE TABLE IF NOT EXISTS ai_agent_approvals (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    task_id UUID NOT NULL REFERENCES ai_agent_tasks(id) ON DELETE CASCADE,
    step_id UUID NOT NULL REFERENCES ai_agent_steps(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(users_id) ON DELETE CASCADE,
    action_type VARCHAR(64) NOT NULL,
    action_summary TEXT NOT NULL,
    impact_level VARCHAR(32) NOT NULL DEFAULT 'MEDIUM',
    payload TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    token VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    decided_at TIMESTAMP WITHOUT TIME ZONE,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_agent_approvals_user_status ON ai_agent_approvals(user_id, status);
CREATE INDEX IF NOT EXISTS idx_agent_approvals_task_step ON ai_agent_approvals(task_id, step_id);
CREATE INDEX IF NOT EXISTS idx_agent_approvals_token ON ai_agent_approvals(token);

CREATE TABLE IF NOT EXISTS ai_proactive_insights (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    target_role VARCHAR(32) NOT NULL,
    target_user_id UUID REFERENCES users(users_id) ON DELETE CASCADE,
    category VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    summary TEXT NOT NULL,
    evidence TEXT,
    suggested_action TEXT,
    suggested_goal TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    dedup_key VARCHAR(128) NOT NULL UNIQUE,
    priority VARCHAR(16) NOT NULL DEFAULT 'MEDIUM',
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at TIMESTAMP WITHOUT TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_ai_insights_role_user ON ai_proactive_insights(target_role, target_user_id, status);
CREATE INDEX IF NOT EXISTS idx_ai_insights_status_priority ON ai_proactive_insights(status, priority);
CREATE INDEX IF NOT EXISTS idx_ai_insights_created_at ON ai_proactive_insights(created_at DESC);
