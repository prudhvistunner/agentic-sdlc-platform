package com.agenticsdlc.orchestrator.governance;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
public record ApprovalReview(UUID workflowId, WorkflowStatus workflowStatus, UUID planningAttemptId,
        int requirementVersion, int planVersion, String fingerprint, String approvalStatus,
        List<TaskPermission> taskPermissions, boolean executionEnabled, DecisionRecord decision) {
    public record TaskPermission(String taskId, String type, String proposedRisk, boolean planApprovalRequired,
            boolean separateReleaseApprovalRequired) { }
    public record DecisionRecord(PlanApproval.Decision decision, String operator, String rationale, Instant decidedAt) { }
}
