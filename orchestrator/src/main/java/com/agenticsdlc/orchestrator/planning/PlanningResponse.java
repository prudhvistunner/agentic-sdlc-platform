package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PlanningResponse(UUID workflowId, WorkflowStatus workflowStatus, int requirementVersion,
        int planVersion, List<Attempt> attempts) {
    public record Attempt(UUID correlationId, UUID sourceAnalysisId, int requirementVersion, int planVersion,
            PlanningAttempt.Status status, PlanProposal proposal, String provider, Long durationMs,
            String failureCategory, String diagnosticCode, Instant startedAt, Instant completedAt, List<SourceSnapshot.FileIdentity> sourceFiles) { }
}
