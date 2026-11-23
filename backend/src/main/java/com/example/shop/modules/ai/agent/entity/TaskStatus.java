package com.example.shop.modules.ai.agent.entity;

public enum TaskStatus {
    TASK_CREATED,
    TASK_ANALYZING,
    PLAN_READY,
    EXECUTING,
    WAITING_FOR_CONFIRMATION,
    VERIFYING,
    COMPLETED,
    PARTIALLY_COMPLETED,
    FAILED,
    CANCELLED
}
