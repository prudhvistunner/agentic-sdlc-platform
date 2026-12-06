package com.agenticsdlc.orchestrator.workflow.contracts;

public enum FailureCategory {
    NONE,
    VALIDATION,
    POLICY,
    EXECUTION,
    TIMEOUT,
    INFRASTRUCTURE,
    CANCELLED
}
