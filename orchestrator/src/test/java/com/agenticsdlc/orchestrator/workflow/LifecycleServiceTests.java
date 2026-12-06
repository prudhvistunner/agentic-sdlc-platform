package com.agenticsdlc.orchestrator.workflow;

import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;
import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.ScenarioType;
import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.TaskType;
import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LifecycleServiceTests {

    @Test
    void workflowAllowsPermittedTransitionAndRejectsTerminalTransition() {
        WorkflowLifecycleService lifecycle = new WorkflowLifecycleService();
        WorkflowRun workflow = new WorkflowRun("Test", "Create service", "Create service", ScenarioType.GREENFIELD);

        lifecycle.transition(workflow, WorkflowStatus.ANALYZING);
        lifecycle.transition(workflow, WorkflowStatus.PLANNING);
        lifecycle.transition(workflow, WorkflowStatus.AWAITING_APPROVAL);
        lifecycle.transition(workflow, WorkflowStatus.RUNNING);
        lifecycle.transition(workflow, WorkflowStatus.VALIDATING);

        assertEquals(WorkflowStatus.VALIDATING, workflow.getStatus());

        lifecycle.transition(workflow, WorkflowStatus.COMPLETED);
        assertNotNull(workflow.getCompletedAt());
        assertThrows(InvalidStateTransitionException.class,
                () -> lifecycle.transition(workflow, WorkflowStatus.RUNNING));
    }

    @Test
    void taskSupportsRetryInvalidationAndRollbackPaths() {
        TaskLifecycleService lifecycle = new TaskLifecycleService();
        WorkflowTask task = new WorkflowTask(java.util.UUID.randomUUID(), "Test task", "Run tests",
                TaskType.TESTING, RiskLevel.MEDIUM, false, 2, 1);

        lifecycle.transition(task, TaskStatus.READY);
        lifecycle.transition(task, TaskStatus.RUNNING);
        lifecycle.transition(task, TaskStatus.FAILED);
        lifecycle.transition(task, TaskStatus.RETRY_PENDING);
        lifecycle.transition(task, TaskStatus.READY);

        assertEquals(TaskStatus.READY, task.getStatus());
        assertThrows(InvalidStateTransitionException.class,
                () -> lifecycle.transition(task, TaskStatus.SUCCEEDED));
    }

    @Test
    void taskRejectsIllegalTerminalTransition() {
        TaskLifecycleService lifecycle = new TaskLifecycleService();
        WorkflowTask task = new WorkflowTask(java.util.UUID.randomUUID(), "Skipped task", null,
                TaskType.DOCUMENTATION, RiskLevel.LOW, false, 0, 1);

        lifecycle.transition(task, TaskStatus.SKIPPED);

        assertThrows(InvalidStateTransitionException.class,
                () -> lifecycle.transition(task, TaskStatus.RUNNING));
    }
}
