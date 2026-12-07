package com.agenticsdlc.orchestrator.workflow;

import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class TaskLifecycleService {

    public void transition(WorkflowTask task, TaskStatus target) {
        transition(task, target, Instant.now());
    }

    public void transition(WorkflowTask task, TaskStatus target, Instant timestamp) {
        task.transitionTo(target, timestamp);
    }
}
