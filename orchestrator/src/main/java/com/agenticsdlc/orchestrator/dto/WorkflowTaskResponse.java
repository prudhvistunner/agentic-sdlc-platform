package com.agenticsdlc.orchestrator.dto;

import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.TaskType;

import java.time.Instant;
import java.util.UUID;

public record WorkflowTaskResponse(
        UUID id,
        UUID workflowRunId,
        String taskName,
        String description,
        TaskType taskType,
        TaskStatus status,
        RiskLevel riskLevel,
        boolean approvalRequired,
        int attemptCount,
        int maxRetries,
        int planVersion,
        Instant createdAt,
        Instant updatedAt,
        Instant startedAt,
        Instant completedAt,
        String failureReason) {
}
