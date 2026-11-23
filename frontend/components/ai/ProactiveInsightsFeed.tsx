"use client";

import React, { useState } from "react";
import { ProactiveInsightDto } from "@/types/ai-agent";

interface Props {
  insights: ProactiveInsightDto[];
  onAct: (insightId: string) => Promise<void>;
  onDismiss: (insightId: string) => Promise<void>;
}

export default function ProactiveInsightsFeed({ insights, onAct, onDismiss }: Props) {
  const [explanations, setExplanations] = useState<
    Record<string, { loading: boolean; text?: string; open: boolean }>
  >({});

  if (!insights || insights.length === 0) return null;

  const handleExplain = async (insightId: string) => {
    const current = explanations[insightId];
    if (current && current.text) {
      setExplanations((prev) => ({
        ...prev,
        [insightId]: { ...prev[insightId], open: !prev[insightId].open },
      }));
      return;
    }

    setExplanations((prev) => ({
      ...prev,
      [insightId]: { loading: true, open: true },
    }));

    try {
      const res = await fetch(`/api/ai/agent/insights/${insightId}/explain`, {
        method: "POST",
      });
      if (res.ok) {
        const data = await res.json();
        setExplanations((prev) => ({
          ...prev,
          [insightId]: { loading: false, text: data.explanation, open: true },
        }));
      } else {
        setExplanations((prev) => ({
          ...prev,
          [insightId]: {
            loading: false,
            text: "Could not generate reasoning for this insight.",
            open: true,
          },
        }));
      }
    } catch {
      setExplanations((prev) => ({
        ...prev,
        [insightId]: {
          loading: false,
          text: "Network error fetching explanation.",
          open: true,
        },
      }));
    }
  };

  return (
    <section className="agentInsightsSection" aria-label="Proactive Intelligence Insights">
      <div className="agentInsightsHeader">
        <h2>Proactive Insights & Opportunities</h2>
        <span style={{ fontSize: "0.75rem", color: "#64748b" }}>{insights.length} active</span>
      </div>
      <div>
        {insights.map((insight) => {
          const exp = explanations[insight.id];
          return (
            <article key={insight.id} className="insightCard" style={{ flexDirection: "column" }}>
              <div style={{ display: "flex", justifyContent: "space-between", width: "100%", alignItems: "flex-start", gap: "1rem" }}>
                <div className="insightContent" style={{ flex: 1 }}>
                  <div style={{ display: "flex", alignItems: "center", gap: "0.5rem" }}>
                    <span
                      style={{
                        fontSize: "0.6875rem",
                        fontWeight: 700,
                        padding: "0.125rem 0.375rem",
                        borderRadius: "0.25rem",
                        background: insight.priority === "HIGH" ? "#fee2e2" : "#f1f5f9",
                        color: insight.priority === "HIGH" ? "#b91c1c" : "#475569",
                      }}
                    >
                      {insight.priority}
                    </span>
                    <h3>{insight.title}</h3>
                  </div>
                  <p>{insight.summary}</p>
                  {insight.suggestedAction && (
                    <p style={{ fontSize: "0.75rem", color: "#0284c7", fontWeight: 500, margin: 0 }}>
                      Recommended: {insight.suggestedAction}
                    </p>
                  )}
                </div>
                <div className="insightActions">
                  <button
                    type="button"
                    className="btnSecondarySm"
                    onClick={() => void handleExplain(insight.id)}
                  >
                    {exp?.open ? "Hide Reasoning" : "Explain"}
                  </button>
                  <button type="button" className="btnPrimarySm" onClick={() => void onAct(insight.id)}>
                    Act With AI
                  </button>
                  <button type="button" className="btnSecondarySm" onClick={() => void onDismiss(insight.id)}>
                    Dismiss
                  </button>
                </div>
              </div>

              {exp?.open && (
                <div
                  style={{
                    marginTop: "0.5rem",
                    padding: "0.5rem 0.75rem",
                    background: "#f8fafc",
                    borderLeft: "3px solid #0284c7",
                    borderRadius: "0.25rem",
                    fontSize: "0.75rem",
                    color: "#334155",
                    width: "100%",
                  }}
                >
                  {exp.loading ? (
                    <em>Analyzing insight evidence and context...</em>
                  ) : (
                    <div>
                      <strong>AI Explanation:</strong> {exp.text}
                    </div>
                  )}
                </div>
              )}
            </article>
          );
        })}
      </div>
    </section>
  );
}
