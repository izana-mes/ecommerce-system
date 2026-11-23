"use client";

import React, { useState, useEffect } from "react";
import { AutomationRuleDto, CreateAutomationRuleRequest } from "@/types/ai-agent";

interface Props {
  onRunGoal?: (goal: string) => void;
}

export default function AutomationRuleManager({ onRunGoal }: Props) {
  const [rules, setRules] = useState<AutomationRuleDto[]>([]);
  const [loading, setLoading] = useState(false);
  const [showCreate, setShowCreate] = useState(false);
  const [expanded, setExpanded] = useState(false);
  const [error, setError] = useState("");
  const [form, setForm] = useState<CreateAutomationRuleRequest>({
    name: "",
    description: "",
    triggerType: "SCHEDULE",
    actionGoal: "",
  });

  const loadRules = async () => {
    setLoading(true);
    try {
      const res = await fetch("/api/ai/agent/automations", { cache: "no-store" });
      if (res.ok) {
        const data = await res.json();
        setRules(data.content || []);
      }
    } catch {
      // silent
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    if (expanded) {
      void loadRules();
    }
  }, [expanded]);

  const handleToggle = async (rule: AutomationRuleDto) => {
    const action = rule.isEnabled ? "disable" : "enable";
    try {
      const res = await fetch(`/api/ai/agent/automations/${rule.id}/${action}`, {
        method: "PUT",
      });
      if (res.ok) {
        void loadRules();
      }
    } catch {
      setError("Failed to update automation rule status.");
    }
  };

  const handleDelete = async (id: string) => {
    try {
      const res = await fetch(`/api/ai/agent/automations/${id}`, {
        method: "DELETE",
      });
      if (res.ok) {
        void loadRules();
      }
    } catch {
      setError("Failed to delete rule.");
    }
  };

  const handleCreateSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!form.name.trim() || !form.actionGoal.trim()) return;

    try {
      const res = await fetch("/api/ai/agent/automations", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(form),
      });

      if (!res.ok) {
        const data = await res.json().catch(() => ({}));
        setError(data.error || "Failed to create automation rule.");
        return;
      }

      setForm({ name: "", description: "", triggerType: "SCHEDULE", actionGoal: "" });
      setShowCreate(false);
      void loadRules();
    } catch {
      setError("Network issue creating automation rule.");
    }
  };

  return (
    <section className="agentInsightsSection" style={{ marginTop: "1rem" }}>
      <div className="agentInsightsHeader">
        <div style={{ display: "flex", alignItems: "center", gap: "0.5rem" }}>
          <h2>Autonomous Workflow Automations</h2>
          <span style={{ fontSize: "0.75rem", color: "#64748b" }}>
            {rules.length} configured
          </span>
        </div>
        <div style={{ display: "flex", gap: "0.5rem" }}>
          <button
            type="button"
            className="btnSecondarySm"
            onClick={() => setExpanded(!expanded)}
          >
            {expanded ? "Hide Automations" : "Manage Automations"}
          </button>
          {expanded && (
            <button
              type="button"
              className="btnPrimarySm"
              onClick={() => setShowCreate(!showCreate)}
            >
              {showCreate ? "Cancel" : "+ New Rule"}
            </button>
          )}
        </div>
      </div>

      {expanded && (
        <div>
          {error && (
            <div style={{ padding: "0.5rem", marginBottom: "0.5rem", background: "#fee2e2", color: "#b91c1c", borderRadius: "0.375rem", fontSize: "0.75rem" }}>
              {error}
            </div>
          )}

          {showCreate && (
            <form onSubmit={handleCreateSubmit} style={{ background: "#ffffff", border: "1px solid #cbd5e1", borderRadius: "0.5rem", padding: "1rem", marginBottom: "1rem" }}>
              <h4 style={{ margin: "0 0 0.75rem 0", fontSize: "0.875rem", color: "#0f172a" }}>Create Autonomous Automation Rule</h4>
              <div style={{ display: "grid", gap: "0.75rem" }}>
                <div>
                  <label style={{ display: "block", fontSize: "0.75rem", fontWeight: 600, color: "#475569", marginBottom: "0.25rem" }}>Rule Name</label>
                  <input
                    type="text"
                    required
                    style={{ width: "100%", padding: "0.375rem 0.5rem", borderRadius: "0.25rem", border: "1px solid #cbd5e1", fontSize: "0.8125rem" }}
                    placeholder="e.g. Daily Stock Replenishment Check"
                    value={form.name}
                    onChange={(e) => setForm({ ...form, name: e.target.value })}
                  />
                </div>
                <div>
                  <label style={{ display: "block", fontSize: "0.75rem", fontWeight: 600, color: "#475569", marginBottom: "0.25rem" }}>Trigger Mode</label>
                  <select
                    style={{ width: "100%", padding: "0.375rem 0.5rem", borderRadius: "0.25rem", border: "1px solid #cbd5e1", fontSize: "0.8125rem" }}
                    value={form.triggerType}
                    onChange={(e) => setForm({ ...form, triggerType: e.target.value as "SCHEDULE" | "MANUAL" })}
                  >
                    <option value="SCHEDULE">Scheduled (Autonomous Periodic Evaluation)</option>
                    <option value="MANUAL">Manual / On-Demand Trigger</option>
                  </select>
                </div>
                <div>
                  <label style={{ display: "block", fontSize: "0.75rem", fontWeight: 600, color: "#475569", marginBottom: "0.25rem" }}>Action Goal (Natural Language Instructions)</label>
                  <textarea
                    required
                    rows={2}
                    style={{ width: "100%", padding: "0.375rem 0.5rem", borderRadius: "0.25rem", border: "1px solid #cbd5e1", fontSize: "0.8125rem" }}
                    placeholder="e.g. Inspect my low stock products and submit resale requests to wholesale suppliers if stock is under 10"
                    value={form.actionGoal}
                    onChange={(e) => setForm({ ...form, actionGoal: e.target.value })}
                  />
                </div>
                <div>
                  <label style={{ display: "block", fontSize: "0.75rem", fontWeight: 600, color: "#475569", marginBottom: "0.25rem" }}>Description (Optional)</label>
                  <input
                    type="text"
                    style={{ width: "100%", padding: "0.375rem 0.5rem", borderRadius: "0.25rem", border: "1px solid #cbd5e1", fontSize: "0.8125rem" }}
                    placeholder="Why this rule exists..."
                    value={form.description || ""}
                    onChange={(e) => setForm({ ...form, description: e.target.value })}
                  />
                </div>
                <div style={{ display: "flex", justifyContent: "flex-end", gap: "0.5rem" }}>
                  <button type="button" className="btnSecondarySm" onClick={() => setShowCreate(false)}>
                    Cancel
                  </button>
                  <button type="submit" className="btnPrimarySm">
                    Save Automation
                  </button>
                </div>
              </div>
            </form>
          )}

          {loading ? (
            <p style={{ fontSize: "0.75rem", color: "#64748b" }}>Loading automation rules...</p>
          ) : rules.length === 0 ? (
            <p style={{ fontSize: "0.75rem", color: "#64748b", margin: 0 }}>
              No automation rules defined yet. Create your first autonomous rule to automate repetitive store operations.
            </p>
          ) : (
            <div style={{ display: "flex", flexDirection: "column", gap: "0.5rem" }}>
              {rules.map((rule) => (
                <div
                  key={rule.id}
                  style={{
                    background: "#ffffff",
                    border: "1px solid #cbd5e1",
                    borderRadius: "0.5rem",
                    padding: "0.75rem",
                    display: "flex",
                    justifyContent: "space-between",
                    alignItems: "flex-start",
                    gap: "1rem",
                  }}
                >
                  <div>
                    <div style={{ display: "flex", alignItems: "center", gap: "0.5rem", marginBottom: "0.25rem" }}>
                      <span
                        style={{
                          fontSize: "0.625rem",
                          fontWeight: 700,
                          padding: "0.125rem 0.375rem",
                          borderRadius: "0.25rem",
                          background: rule.triggerType === "SCHEDULE" ? "#dcfce7" : "#e0e7ff",
                          color: rule.triggerType === "SCHEDULE" ? "#15803d" : "#3730a3",
                        }}
                      >
                        {rule.triggerType}
                      </span>
                      <strong style={{ fontSize: "0.8125rem", color: "#0f172a" }}>{rule.name}</strong>
                      <span
                        style={{
                          fontSize: "0.6875rem",
                          color: rule.isEnabled ? "#16a34a" : "#94a3b8",
                          fontWeight: 600,
                        }}
                      >
                        {rule.isEnabled ? "ACTIVE" : "PAUSED"}
                      </span>
                    </div>
                    <p style={{ fontSize: "0.75rem", color: "#475569", margin: "0 0 0.25rem 0" }}>
                      <strong>Goal:</strong> {rule.actionGoal}
                    </p>
                    <div style={{ fontSize: "0.6875rem", color: "#64748b" }}>
                      Runs: {rule.runCount} {rule.lastRunAt ? `• Last run: ${new Date(rule.lastRunAt).toLocaleString()}` : "• Never run"}
                    </div>
                  </div>
                  <div style={{ display: "flex", gap: "0.375rem", flexShrink: 0 }}>
                    {onRunGoal && (
                      <button
                        type="button"
                        className="btnPrimarySm"
                        style={{ background: "#475569" }}
                        onClick={() => onRunGoal(rule.actionGoal)}
                      >
                        Run Now
                      </button>
                    )}
                    <button
                      type="button"
                      className="btnSecondarySm"
                      onClick={() => void handleToggle(rule)}
                    >
                      {rule.isEnabled ? "Pause" : "Enable"}
                    </button>
                    <button
                      type="button"
                      className="btnSecondarySm"
                      style={{ color: "#b91c1c" }}
                      onClick={() => void handleDelete(rule.id)}
                    >
                      Delete
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </section>
  );
}
