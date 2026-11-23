"use client";

import React, { useState, useEffect, FormEvent } from "react";
import { TaskDetailDto, ProactiveInsightDto, AgentContextProps } from "@/types/ai-agent";
import AgentTaskTimeline from "./AgentTaskTimeline";
import AgentApprovalCard from "./AgentApprovalCard";
import ProactiveInsightsFeed from "./ProactiveInsightsFeed";
import AutomationRuleManager from "./AutomationRuleManager";
import "./agent.css";

interface Props {
  role?: string;
  presetGoals?: string[];
  context?: AgentContextProps;
}

export default function AgentConsole({ role = "CUSTOMER", presetGoals = [], context }: Props) {
  const [goal, setGoal] = useState("");
  const [executing, setExecuting] = useState(false);
  const [currentTask, setCurrentTask] = useState<TaskDetailDto | null>(null);
  const [insights, setInsights] = useState<ProactiveInsightDto[]>([]);
  const [error, setError] = useState("");

  const loadInsights = async () => {
    try {
      const res = await fetch("/api/ai/agent/insights", { cache: "no-store" });
      if (res.ok) {
        const data = await res.json();
        setInsights(data.content || []);
      }
    } catch {
      // silent
    }
  };

  useEffect(() => {
    void loadInsights();
  }, []);

  const handleStartTask = async (taskGoal: string) => {
    if (!taskGoal.trim() || executing) return;
    setExecuting(true);
    setError("");

    try {
      const res = await fetch("/api/ai/agent/tasks", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ goal: taskGoal.trim(), context: context ?? null }),
      });

      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        setError(data.error || "Failed to launch autonomous task.");
        return;
      }

      setCurrentTask(data);
      setGoal("");
      void loadInsights();
    } catch {
      setError("Network connection issue. Please retry.");
    } finally {
      setExecuting(false);
    }
  };

  const handleResumeTask = async (taskId: string) => {
    setExecuting(true);
    setError("");
    try {
      const res = await fetch(`/api/ai/agent/tasks/${taskId}/resume`, {
        method: "POST",
      });
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        setError(data.error || "Failed to resume task.");
        return;
      }
      setCurrentTask(data);
    } catch {
      setError("Network connection issue while resuming task.");
    } finally {
      setExecuting(false);
    }
  };

  const handleDecideApproval = async (approvalId: string, approved: boolean, note?: string) => {
    try {
      const res = await fetch(`/api/ai/agent/approvals/${approvalId}/decide`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ approved, note }),
      });

      if (res.ok) {
        const updatedTask = await res.json();
        setCurrentTask(updatedTask);
      }
    } catch {
      setError("Failed to submit approval choice.");
    }
  };

  const handleActOnInsight = async (insightId: string) => {
    setExecuting(true);
    try {
      const res = await fetch(`/api/ai/agent/insights/${insightId}/act`, {
        method: "POST",
      });
      if (res.ok) {
        const task = await res.json();
        setCurrentTask(task);
        void loadInsights();
      }
    } finally {
      setExecuting(false);
    }
  };

  const handleDismissInsight = async (insightId: string) => {
    await fetch(`/api/ai/agent/insights/${insightId}/dismiss`, { method: "POST" });
    void loadInsights();
  };

  return (
    <div className="agentContainer">
      <header className="agentHeader">
        <h1>Autonomous AI Platform Agent</h1>
        <p>
          State your business outcome naturally. The agent plans operations, coordinates backend tools, verifies results, and requests confirmation for sensitive actions.
        </p>
      </header>

      <ProactiveInsightsFeed
        insights={insights}
        onAct={handleActOnInsight}
        onDismiss={handleDismissInsight}
      />

      <AutomationRuleManager onRunGoal={(g) => void handleStartTask(g)} />

      <section className="agentComposer">
        <form
          onSubmit={(e: FormEvent) => {
            e.preventDefault();
            void handleStartTask(goal);
          }}
        >
          <textarea
            className="agentTextarea"
            value={goal}
            onChange={(e) => setGoal(e.target.value)}
            placeholder="Describe what you want to achieve (e.g. 'Find matching items under 800,000 VND and prepare checkout', 'Audit low stock inventory and find supplier replenishment')..."
            rows={3}
            disabled={executing}
          />

          {presetGoals.length > 0 && (
            <div className="agentPresetRow">
              {presetGoals.map((p, idx) => (
                <button
                  type="button"
                  key={idx}
                  className="presetChip"
                  onClick={() => {
                    setGoal(p);
                    void handleStartTask(p);
                  }}
                >
                  {p}
                </button>
              ))}
            </div>
          )}

          <div className="agentComposerFooter">
            <button
              type="submit"
              className="btnExecute"
              disabled={!goal.trim() || executing}
            >
              {executing ? "Planning & Executing…" : "Execute Objective"}
            </button>
          </div>
        </form>
      </section>

      {error && (
        <div style={{ padding: "0.75rem", background: "#fee2e2", color: "#b91c1c", borderRadius: "0.5rem", fontSize: "0.875rem" }} role="alert">
          {error}
        </div>
      )}

      {currentTask && (
        <article className="taskCard">
          <div className="taskCardHeader">
            <div>
              <h2 className="taskTitle">{currentTask.title}</h2>
              <p style={{ margin: "0.25rem 0 0 0", fontSize: "0.8125rem", color: "#64748b" }}>
                Goal: {currentTask.goal}
              </p>
            </div>
            <span className={`taskBadge badge${currentTask.status}`}>
              {currentTask.status.replace(/_/g, " ")}
            </span>
          </div>

          <AgentTaskTimeline steps={currentTask.steps} />

          {currentTask.pendingApprovals && currentTask.pendingApprovals.length > 0 && (
            <div>
              {currentTask.pendingApprovals.map((appr) => (
                <AgentApprovalCard
                  key={appr.id}
                  approval={appr}
                  onDecide={handleDecideApproval}
                />
              ))}
            </div>
          )}

          {currentTask.resultSummary && (
            <div className="resultSummaryBox">
              <h4>Execution Summary & Verification</h4>
              <p>{currentTask.resultSummary}</p>
            </div>
          )}

          {(currentTask.status === "PARTIALLY_COMPLETED" || currentTask.status === "FAILED") && (
            <div style={{ marginTop: "1rem", display: "flex", gap: "0.5rem" }}>
              <button
                type="button"
                className="btnExecute"
                style={{ padding: "0.4rem 0.85rem", fontSize: "0.8125rem", background: "#0284c7" }}
                disabled={executing}
                onClick={() => void handleResumeTask(currentTask.id)}
              >
                {executing ? "Resuming…" : "Resume Execution"}
              </button>
            </div>
          )}
        </article>
      )}
    </div>
  );
}
