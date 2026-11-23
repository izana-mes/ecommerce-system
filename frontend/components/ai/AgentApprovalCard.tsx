"use client";

import React, { useState } from "react";
import { ApprovalDetailDto } from "@/types/ai-agent";

interface Props {
  approval: ApprovalDetailDto;
  onDecide: (approvalId: string, approved: boolean, note?: string) => Promise<void>;
}

export default function AgentApprovalCard({ approval, onDecide }: Props) {
  const [submitting, setSubmitting] = useState(false);

  const handleAction = async (approved: boolean) => {
    setSubmitting(true);
    try {
      await onDecide(approval.id, approved);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="approvalBanner" role="region" aria-label="Human in the loop approval">
      <h4>Action Confirmation Required ({approval.impactLevel} Impact)</h4>
      <p>{approval.actionSummary}</p>
      <div className="approvalBtnRow">
        <button
          className="btnApprove"
          disabled={submitting}
          onClick={() => void handleAction(true)}
        >
          {submitting ? "Processing…" : "Approve & Execute"}
        </button>
        <button
          className="btnReject"
          disabled={submitting}
          onClick={() => void handleAction(false)}
        >
          {submitting ? "Processing…" : "Reject Action"}
        </button>
      </div>
    </div>
  );
}
