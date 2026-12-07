package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import java.time.Instant;
import java.util.*;

public record GenerationResponse(UUID workflowId, WorkflowStatus workflowStatus, List<Attempt> attempts) {
    public record Attempt(UUID correlationId, UUID planningAttemptId, int requirementVersion, int planVersion,
            GenerationAttempt.Status status, String provider, Long durationMs, String failureCategory,
            Instant startedAt, Instant completedAt, List<GeneratedArtifact.Identity> files, List<String> limitations,
            boolean buildVerified, boolean releaseAuthorized) { }
}
