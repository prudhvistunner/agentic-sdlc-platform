package com.agenticsdlc.orchestrator.model;

public enum TaskStatus {
    PENDING,
    READY,
    AWAITING_APPROVAL,
    RUNNING,
    SUCCEEDED,
    FAILED,
    RETRY_PENDING,
    BLOCKED,
    INVALIDATED,
    ROLLED_BACK,
    SKIPPED
}
