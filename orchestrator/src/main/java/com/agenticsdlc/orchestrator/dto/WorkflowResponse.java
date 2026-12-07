package com.agenticsdlc.orchestrator.dto;

import com.agenticsdlc.orchestrator.model.ScenarioType;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;

import java.time.Instant;
import java.util.UUID;

public record WorkflowResponse(
        UUID id,
        String name,
        String originalRequirement,
        String normalizedRequirement,
        ScenarioType scenarioType,
        WorkflowStatus status,
        int requirementVersion,
        int planVersion,
        Instant createdAt,
        Instant updatedAt,
        Instant startedAt,
        Instant completedAt,
        String failureReason) {
}
