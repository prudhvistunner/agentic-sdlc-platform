package com.agenticsdlc.orchestrator.workflow.gates;

import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;


public final class EntryGateEvaluator {

    public GateResult evaluate(WorkflowStatus workflowStatus, TaskStatus taskStatus,
                               boolean hasSuccessfulPrerequisites, int attemptCount,
                               int maxRetries, boolean approvalRequired, RiskLevel riskLevel) {
        if (workflowStatus != WorkflowStatus.PLANNING
                && workflowStatus != WorkflowStatus.AWAITING_APPROVAL
                && workflowStatus != WorkflowStatus.RUNNING) {
            return GateResult.reject("Workflow is not in an executable state");
        }
        if (taskStatus != TaskStatus.PENDING && taskStatus != TaskStatus.READY
                && taskStatus != TaskStatus.RETRY_PENDING) {
            return GateResult.reject("Task is not eligible");
        }
        if (!hasSuccessfulPrerequisites) return GateResult.reject("Mandatory prerequisites are incomplete");
        if (attemptCount >= maxRetries + 1) return GateResult.reject("Execution attempt budget exhausted");
        if (approvalRequired || riskLevel == RiskLevel.HIGH || riskLevel == RiskLevel.CRITICAL) {
            return GateResult.reject("Approval-required or high-risk tasks fail closed");
        }
        if (riskLevel == null) return GateResult.reject("Risk level is required");
        return GateResult.allow();
    }
}
