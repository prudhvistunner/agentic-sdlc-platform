package com.agenticsdlc.orchestrator.workflow;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class TaskDependencyValidator {

    private final WorkflowTaskRepository taskRepository;

    public TaskDependencyValidator(WorkflowTaskRepository taskRepository) {
        this.taskRepository = taskRepository;
    }

    public void validate(UUID workflowRunId, UUID taskId, UUID dependsOnTaskId) {
        if (taskId.equals(dependsOnTaskId)) {
            throw new InvalidRequestException("A task cannot depend on itself");
        }

        WorkflowTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new InvalidRequestException("Dependent task does not exist"));
        WorkflowTask dependency = taskRepository.findById(dependsOnTaskId)
                .orElseThrow(() -> new InvalidRequestException("Dependency task does not exist"));

        if (!task.getWorkflowRunId().equals(workflowRunId)
                || !dependency.getWorkflowRunId().equals(workflowRunId)) {
            throw new InvalidRequestException("Task dependency cannot cross workflow boundaries");
        }
    }
}
