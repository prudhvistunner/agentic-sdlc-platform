package com.agenticsdlc.orchestrator.governance;
import jakarta.validation.constraints.*;
import java.util.UUID;
public record ApprovalRequest(@NotNull UUID planningAttemptId, @Min(1) int requirementVersion,
        @Min(1) int planVersion, @NotBlank @Pattern(regexp="[a-f0-9]{64}") String fingerprint,
        @NotNull PlanApproval.Decision decision, @NotBlank @Size(max=1000) String rationale) { }
