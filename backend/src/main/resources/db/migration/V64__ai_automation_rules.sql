-- V64: AI Automation Rules and Scheduled Execution schema
-- Enables users to create scheduled or event-driven automation rules executed by AI agents

CREATE TABLE IF NOT EXISTS ai_automation_rules (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(users_id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    trigger_type VARCHAR(32) NOT NULL,
    trigger_config JSONB,
    action_goal TEXT NOT NULL,
    is_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    last_run_at TIMESTAMP WITHOUT TIME ZONE,
    next_run_at TIMESTAMP WITHOUT TIME ZONE,
    run_count BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS ai_automation_executions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    rule_id UUID NOT NULL REFERENCES ai_automation_rules(id) ON DELETE CASCADE,
    triggered_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(32) NOT NULL,
    task_id UUID,
    result_summary TEXT
);

CREATE INDEX IF NOT EXISTS idx_automation_rules_user ON ai_automation_rules(user_id);
CREATE INDEX IF NOT EXISTS idx_automation_rules_enabled ON ai_automation_rules(is_enabled, next_run_at);
CREATE INDEX IF NOT EXISTS idx_automation_executions_rule ON ai_automation_executions(rule_id, triggered_at DESC);
