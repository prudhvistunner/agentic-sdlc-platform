package com.agenticsdlc.orchestrator.workflow;

import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;
import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

@Component
public class WorkflowLifecycleService {

    private static final Map<WorkflowStatus, Set<WorkflowStatus>> ALLOWED_TRANSITIONS = Map.ofEntries(
            Map.entry(WorkflowStatus.CREATED, Set.of(WorkflowStatus.ANALYZING, WorkflowStatus.REJECTED,
                    WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.ANALYZING, Set.of(WorkflowStatus.AWAITING_CLARIFICATION,
                    WorkflowStatus.PLANNING, WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.AWAITING_CLARIFICATION, Set.of(WorkflowStatus.ANALYZING,
                    WorkflowStatus.REJECTED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.PLANNING, Set.of(WorkflowStatus.AWAITING_APPROVAL,
                    WorkflowStatus.RUNNING, WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.AWAITING_APPROVAL, Set.of(WorkflowStatus.RUNNING,
                    WorkflowStatus.REJECTED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.RUNNING, Set.of(WorkflowStatus.VALIDATING, WorkflowStatus.REPLANNING,
                    WorkflowStatus.ROLLING_BACK, WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.VALIDATING, Set.of(WorkflowStatus.COMPLETED, WorkflowStatus.REPLANNING,
                    WorkflowStatus.ROLLING_BACK, WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.REPLANNING, Set.of(WorkflowStatus.PLANNING, WorkflowStatus.RUNNING,
                    WorkflowStatus.FAILED, WorkflowStatus.SAFE_STOPPED)),
            Map.entry(WorkflowStatus.ROLLING_BACK, Set.of(WorkflowStatus.FAILED,
                    WorkflowStatus.SAFE_STOPPED, WorkflowStatus.REJECTED))
    );

    public void transition(WorkflowRun workflow, WorkflowStatus target) {
        WorkflowStatus current = workflow.getStatus();
        if (current == target) {
            throw new InvalidStateTransitionException("Workflow is already in state " + target);
        }
        Set<WorkflowStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new InvalidStateTransitionException("Workflow transition " + current + " -> " + target + " is not allowed");
        }

        if (workflow.getStartedAt() == null && target != WorkflowStatus.REJECTED
                && target != WorkflowStatus.SAFE_STOPPED) {
            workflow.setStartedAt(Instant.now());
        }
        if (target == WorkflowStatus.COMPLETED || target == WorkflowStatus.FAILED
                || target == WorkflowStatus.SAFE_STOPPED || target == WorkflowStatus.REJECTED) {
            workflow.setCompletedAt(Instant.now());
        }
        workflow.setStatus(target);
    }

    public void fail(WorkflowRun workflow, String failureReason) {
        transition(workflow, WorkflowStatus.FAILED);
        workflow.setFailureReason(failureReason);
    }
}
