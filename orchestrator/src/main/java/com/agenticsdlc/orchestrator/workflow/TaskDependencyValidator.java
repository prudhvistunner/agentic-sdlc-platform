package com.agenticsdlc.orchestrator.workflow;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import com.agenticsdlc.orchestrator.repository.TaskDependencyRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
public class TaskDependencyValidator {

    private final WorkflowTaskRepository taskRepository;
    private final TaskDependencyRepository dependencyRepository;
    private final WorkflowRunRepository workflowRepository;

    public TaskDependencyValidator(WorkflowTaskRepository taskRepository,
                                   TaskDependencyRepository dependencyRepository,
                                   WorkflowRunRepository workflowRepository) {
        this.taskRepository = taskRepository;
        this.dependencyRepository = dependencyRepository;
        this.workflowRepository = workflowRepository;
    }

    public void validate(UUID workflowRunId, UUID taskId, UUID dependsOnTaskId) {
        int planVersion = workflowRepository.findById(workflowRunId)
                .orElseThrow(() -> new InvalidRequestException("Workflow does not exist"))
                .getPlanVersion();
        validate(workflowRunId, taskId, dependsOnTaskId, planVersion);
    }

    public void validate(UUID workflowRunId, UUID taskId, UUID dependsOnTaskId, int planVersion) {
        if (workflowRunId == null || taskId == null || dependsOnTaskId == null) {
            throw new InvalidRequestException("Workflow and task identifiers are required");
        }
        if (taskId.equals(dependsOnTaskId)) {
            throw new InvalidRequestException("A task cannot depend on itself");
        }
        if (planVersion <= 0) {
            throw new InvalidRequestException("Plan version must be positive");
        }

        Map<UUID, WorkflowTask> tasks = new HashMap<>();
        taskRepository.findAllById(Set.of(taskId, dependsOnTaskId))
                .forEach(task -> tasks.put(task.getId(), task));

        WorkflowTask task = tasks.get(taskId);
        WorkflowTask dependency = tasks.get(dependsOnTaskId);
        if (task == null) throw new InvalidRequestException("Dependent task does not exist");
        if (dependency == null) throw new InvalidRequestException("Dependency task does not exist");
        if (!task.getWorkflowRunId().equals(workflowRunId)
                || !dependency.getWorkflowRunId().equals(workflowRunId)) {
            throw new InvalidRequestException("Task dependency cannot cross workflow boundaries");
        }
        if (task.getPlanVersion() != planVersion || dependency.getPlanVersion() != planVersion) {
            throw new InvalidRequestException("Task dependency plan versions are incompatible");
        }
        if (dependencyRepository.existsByWorkflowRunIdAndTaskIdAndDependsOnTaskIdAndPlanVersion(
                workflowRunId, taskId, dependsOnTaskId, planVersion)) {
            throw new InvalidRequestException("Task dependency already exists");
        }
    }
}
