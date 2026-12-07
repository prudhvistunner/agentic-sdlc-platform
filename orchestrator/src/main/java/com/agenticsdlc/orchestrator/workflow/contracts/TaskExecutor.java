package com.agenticsdlc.orchestrator.workflow.contracts;

public interface TaskExecutor {
    TaskExecutionResult execute(TaskExecutionRequest request);
}
