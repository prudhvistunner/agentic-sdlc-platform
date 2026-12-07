package com.agenticsdlc.orchestrator.analysis;

import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RequirementAnalysisResponse(UUID workflowId, WorkflowStatus workflowStatus,
        int requirementVersion, List<Round> rounds) {
    public record Round(UUID correlationId, int requirementVersion, RequirementAnalysisAttempt.Status status,
            List<ClarificationAnswer> answers, RequirementAnalysis analysis, String provider,
            Long durationMs, String failureCategory, Instant startedAt, Instant completedAt) { }
}
