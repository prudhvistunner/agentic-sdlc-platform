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
import static org.junit.jupiter.api.Assertions.assertNull;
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
    void retryAttemptBoundariesUseInitialAttemptPlusConfiguredRetries() {
        TaskLifecycleService lifecycle = new TaskLifecycleService();
        WorkflowTask zeroRetry = new WorkflowTask(java.util.UUID.randomUUID(), "No retry", null,
                TaskType.TESTING, RiskLevel.LOW, false, 0, 1);
        lifecycle.transition(zeroRetry, TaskStatus.READY, java.time.Instant.parse("2026-01-01T00:00:00Z"));
        lifecycle.transition(zeroRetry, TaskStatus.RUNNING, java.time.Instant.parse("2026-01-01T00:00:00Z"));
        assertEquals(1, zeroRetry.getAttemptCount());
        lifecycle.transition(zeroRetry, TaskStatus.FAILED, java.time.Instant.parse("2026-01-01T00:00:01Z"));
        lifecycle.transition(zeroRetry, TaskStatus.RETRY_PENDING, java.time.Instant.parse("2026-01-01T00:00:01Z"));
        assertThrows(IllegalArgumentException.class,
                () -> lifecycle.transition(zeroRetry, TaskStatus.RUNNING,
                        java.time.Instant.parse("2026-01-01T00:00:02Z")));

        WorkflowTask twoRetries = new WorkflowTask(java.util.UUID.randomUUID(), "Two retries", null,
                TaskType.TESTING, RiskLevel.MEDIUM, false, 2, 1);
        lifecycle.transition(twoRetries, TaskStatus.READY, java.time.Instant.parse("2026-01-01T00:00:00Z"));
        lifecycle.transition(twoRetries, TaskStatus.RUNNING, java.time.Instant.parse("2026-01-01T00:00:00Z"));
        lifecycle.transition(twoRetries, TaskStatus.FAILED, java.time.Instant.parse("2026-01-01T00:00:01Z"));
        lifecycle.transition(twoRetries, TaskStatus.RETRY_PENDING, java.time.Instant.parse("2026-01-01T00:00:01Z"));
        lifecycle.transition(twoRetries, TaskStatus.RUNNING, java.time.Instant.parse("2026-01-01T00:00:01Z"));
        lifecycle.transition(twoRetries, TaskStatus.FAILED, java.time.Instant.parse("2026-01-01T00:00:02Z"));
        lifecycle.transition(twoRetries, TaskStatus.RETRY_PENDING, java.time.Instant.parse("2026-01-01T00:00:02Z"));
        lifecycle.transition(twoRetries, TaskStatus.RUNNING, java.time.Instant.parse("2026-01-01T00:00:02Z"));
        assertEquals(3, twoRetries.getAttemptCount());
        lifecycle.transition(twoRetries, TaskStatus.FAILED, java.time.Instant.parse("2026-01-01T00:00:03Z"));
        lifecycle.transition(twoRetries, TaskStatus.RETRY_PENDING, java.time.Instant.parse("2026-01-01T00:00:03Z"));
        assertThrows(IllegalArgumentException.class,
                () -> lifecycle.transition(twoRetries, TaskStatus.RUNNING,
                        java.time.Instant.parse("2026-01-01T00:00:04Z")));
        assertThrows(IllegalArgumentException.class,
                () -> new WorkflowTask(java.util.UUID.randomUUID(), "Negative", null,
                        TaskType.TESTING, RiskLevel.LOW, false, -1, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new WorkflowTask(java.util.UUID.randomUUID(), "Bad plan", null,
                        TaskType.TESTING, RiskLevel.LOW, false, 0, 0));
        new WorkflowTask(java.util.UUID.randomUUID(), "Maximum retries", null,
                TaskType.TESTING, RiskLevel.LOW, false,
                WorkflowTask.MAX_ADDITIONAL_RETRIES, 1);
        assertThrows(IllegalArgumentException.class,
                () -> new WorkflowTask(java.util.UUID.randomUUID(), "Too many retries", null,
                        TaskType.TESTING, RiskLevel.LOW, false,
                        WorkflowTask.MAX_ADDITIONAL_RETRIES + 1, 1));
    }

    @Test
    void directEntityTransitionsCannotBypassLifecycleRules() {
        java.time.Instant timestamp = java.time.Instant.parse("2026-01-01T00:00:00Z");
        WorkflowRun workflow = new WorkflowRun("Test", "Requirement", "Requirement", ScenarioType.GREENFIELD);
        assertThrows(InvalidStateTransitionException.class,
                () -> workflow.transitionTo(WorkflowStatus.RUNNING, timestamp));

        WorkflowTask task = new WorkflowTask(java.util.UUID.randomUUID(), "Task", null,
                TaskType.TESTING, RiskLevel.LOW, false, 0, 1);
        assertThrows(InvalidStateTransitionException.class,
                () -> task.transitionTo(TaskStatus.SUCCEEDED, timestamp));
    }

    @Test
    void timestampHandlingPreservesFirstStartAndClearsCompletionOnResume() {
        TaskLifecycleService lifecycle = new TaskLifecycleService();
        WorkflowTask task = new WorkflowTask(java.util.UUID.randomUUID(), "Timed task", null,
                TaskType.IMPLEMENTATION, RiskLevel.HIGH, false, 2, 1);
        java.time.Instant firstStart = java.time.Instant.parse("2026-01-01T00:00:00Z");
        java.time.Instant failure = java.time.Instant.parse("2026-01-01T00:00:10Z");

        lifecycle.transition(task, TaskStatus.READY, firstStart);
        lifecycle.transition(task, TaskStatus.RUNNING, firstStart);
        lifecycle.transition(task, TaskStatus.FAILED, failure);
        assertEquals(firstStart, task.getStartedAt());
        assertEquals(failure, task.getCompletedAt());

        lifecycle.transition(task, TaskStatus.RETRY_PENDING, java.time.Instant.parse("2026-01-01T00:00:11Z"));
        lifecycle.transition(task, TaskStatus.RUNNING, java.time.Instant.parse("2026-01-01T00:00:20Z"));
        assertEquals(firstStart, task.getStartedAt());
        assertNull(task.getCompletedAt());
        assertEquals(2, task.getAttemptCount());

        java.time.Instant success = java.time.Instant.parse("2026-01-01T00:00:30Z");
        lifecycle.transition(task, TaskStatus.SUCCEEDED, success);
        assertEquals(success, task.getCompletedAt());

        lifecycle.transition(task, TaskStatus.ROLLED_BACK, java.time.Instant.parse("2026-01-01T00:00:40Z"));
        lifecycle.transition(task, TaskStatus.RETRY_PENDING, java.time.Instant.parse("2026-01-01T00:00:41Z"));
        assertNull(task.getCompletedAt());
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
