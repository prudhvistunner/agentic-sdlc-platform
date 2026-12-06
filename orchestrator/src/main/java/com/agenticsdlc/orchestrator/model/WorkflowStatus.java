package com.agenticsdlc.orchestrator.model;

public enum WorkflowStatus {
    CREATED,
    ANALYZING,
    AWAITING_CLARIFICATION,
    PLANNING,
    AWAITING_APPROVAL,
    RUNNING,
    VALIDATING,
    REPLANNING,
    ROLLING_BACK,
    COMPLETED,
    FAILED,
    SAFE_STOPPED,
    REJECTED
}
