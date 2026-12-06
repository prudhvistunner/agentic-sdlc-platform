package com.agenticsdlc.orchestrator.workflow;

import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;
import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

@Component
public class TaskLifecycleService {

    private static final Map<TaskStatus, Set<TaskStatus>> ALLOWED_TRANSITIONS = Map.ofEntries(
            Map.entry(TaskStatus.PENDING, Set.of(TaskStatus.READY, TaskStatus.AWAITING_APPROVAL,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.READY, Set.of(TaskStatus.AWAITING_APPROVAL, TaskStatus.RUNNING,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.AWAITING_APPROVAL, Set.of(TaskStatus.READY, TaskStatus.RUNNING,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.RUNNING, Set.of(TaskStatus.SUCCEEDED, TaskStatus.FAILED,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED)),
            Map.entry(TaskStatus.SUCCEEDED, Set.of(TaskStatus.INVALIDATED, TaskStatus.ROLLED_BACK)),
            Map.entry(TaskStatus.FAILED, Set.of(TaskStatus.RETRY_PENDING, TaskStatus.BLOCKED,
                    TaskStatus.INVALIDATED, TaskStatus.ROLLED_BACK, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.RETRY_PENDING, Set.of(TaskStatus.READY, TaskStatus.RUNNING,
                    TaskStatus.BLOCKED, TaskStatus.INVALIDATED)),
            Map.entry(TaskStatus.BLOCKED, Set.of(TaskStatus.READY, TaskStatus.INVALIDATED,
                    TaskStatus.ROLLED_BACK, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.INVALIDATED, Set.of(TaskStatus.RETRY_PENDING, TaskStatus.READY,
                    TaskStatus.BLOCKED, TaskStatus.SKIPPED)),
            Map.entry(TaskStatus.ROLLED_BACK, Set.of(TaskStatus.RETRY_PENDING, TaskStatus.BLOCKED,
                    TaskStatus.INVALIDATED, TaskStatus.SKIPPED))
    );

    public void transition(WorkflowTask task, TaskStatus target) {
        transition(task, target, Instant.now());
    }

    public void transition(WorkflowTask task, TaskStatus target, Instant timestamp) {
        TaskStatus current = task.getStatus();
        if (current == target) {
            throw new InvalidStateTransitionException("Task is already in state " + target);
        }
        Set<TaskStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new InvalidStateTransitionException("Task transition " + current + " -> " + target + " is not allowed");
        }

        if (timestamp == null) throw new IllegalArgumentException("Transition timestamp is required");
        if (target == TaskStatus.RUNNING) {
            task.recordAttempt(timestamp);
        }
        task.applyLifecycleStatus(target, timestamp);
    }
}
