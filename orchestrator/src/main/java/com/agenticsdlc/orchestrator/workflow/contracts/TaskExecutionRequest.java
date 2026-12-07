package com.agenticsdlc.orchestrator.workflow.contracts;

import com.agenticsdlc.orchestrator.model.TaskType;

import java.util.Map;
import java.util.UUID;

public record TaskExecutionRequest(UUID workflowId, UUID taskId, int planVersion,
                                   TaskType taskType, int attemptNumber,
                                   String requirementContext, Map<String, String> upstreamOutputs) {
    public TaskExecutionRequest {
        if (workflowId == null || taskId == null) throw new IllegalArgumentException("Task identifiers are required");
        if (planVersion <= 0) throw new IllegalArgumentException("Plan version must be positive");
        if (taskType == null) throw new IllegalArgumentException("Task type is required");
        if (attemptNumber <= 0) throw new IllegalArgumentException("Attempt number must be positive");
        if (requirementContext == null) throw new IllegalArgumentException("Requirement context is required");
        upstreamOutputs = Map.copyOf(upstreamOutputs == null ? Map.of() : upstreamOutputs);
    }
}
