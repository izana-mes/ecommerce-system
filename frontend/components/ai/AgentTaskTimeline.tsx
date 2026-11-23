"use client";

import React from "react";
import { StepDetailDto } from "@/types/ai-agent";

interface Props {
  steps: StepDetailDto[];
}

export default function AgentTaskTimeline({ steps }: Props) {
  if (!steps || steps.length === 0) return null;

  return (
    <div className="timeline" role="list" aria-label="Task execution steps">
      {steps.map((step) => {
        const statusClass = `step${step.status}`;
        return (
          <div key={step.id || step.stepIndex} className={`timelineStep ${statusClass}`} role="listitem">
            <div className="stepContent">
              <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
                <p className="stepTitle">
                  Step {step.stepIndex}: {step.description}
                </p>
                <span className={`taskBadge badge${step.status}`}>
                  {step.requiresApproval && step.approvalStatus === "PENDING"
                    ? "Awaiting Approval"
                    : step.status === "REQUIRES_RECONCILIATION"
                    ? "Reconciliation Required"
                    : step.status}
                </span>
              </div>
              {step.errorMessage && (
                <div style={{ color: "#dc2626", fontSize: "0.75rem", marginTop: "0.25rem" }}>
                  Error: {step.errorMessage}
                </div>
              )}
              {step.outputData && step.status === "COMPLETED" && (
                <div className="stepOutput">
                  {formatOutput(step.outputData)}
                </div>
              )}
            </div>
          </div>
        );
      })}
    </div>
  );
}

function formatOutput(raw: string): string {
  try {
    const parsed = JSON.parse(raw);
    if (typeof parsed === "object" && parsed !== null) {
      if (parsed.message) return parsed.message;
      if (parsed.items && Array.isArray(parsed.items)) {
        return `Found ${parsed.items.length} item(s).`;
      }
      return JSON.stringify(parsed, null, 2);
    }
    return String(parsed);
  } catch {
    return raw;
  }
}
