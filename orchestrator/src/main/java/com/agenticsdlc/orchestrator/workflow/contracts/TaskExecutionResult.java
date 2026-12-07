package com.agenticsdlc.orchestrator.workflow.contracts;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record TaskExecutionResult(UUID workflowId, UUID taskId, int planVersion, int attemptNumber,
                                  ExecutionOutcome outcome, Map<String, String> outputContext,
                                  FailureCategory failureCategory, String sanitizedFailureReason,
                                  Instant startedAt, Instant completedAt, List<String> artifactReferences) {
    public TaskExecutionResult {
        if (workflowId == null || taskId == null) throw new IllegalArgumentException("Task identifiers are required");
        if (planVersion <= 0 || attemptNumber <= 0) throw new IllegalArgumentException("Plan and attempt versions must be positive");
        if (outcome == null) throw new IllegalArgumentException("Execution outcome is required");
        if (startedAt == null || completedAt == null) throw new IllegalArgumentException("Execution timestamps are required");
        outputContext = Map.copyOf(outputContext == null ? Map.of() : outputContext);
        artifactReferences = List.copyOf(artifactReferences == null ? List.of() : artifactReferences);
    }
}
