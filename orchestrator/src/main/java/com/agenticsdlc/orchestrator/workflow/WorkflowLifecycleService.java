package com.agenticsdlc.orchestrator.workflow;

import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class WorkflowLifecycleService {

    public void transition(WorkflowRun workflow, WorkflowStatus target) {
        transition(workflow, target, Instant.now());
    }

    public void transition(WorkflowRun workflow, WorkflowStatus target, Instant timestamp) {
        workflow.transitionTo(target, timestamp);
    }

    public void fail(WorkflowRun workflow, String failureReason) {
        transition(workflow, WorkflowStatus.FAILED);
        workflow.setFailureReason(failureReason);
    }
}
