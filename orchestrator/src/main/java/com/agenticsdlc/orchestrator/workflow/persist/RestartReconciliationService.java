package com.agenticsdlc.orchestrator.workflow.persist;

import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import com.agenticsdlc.orchestrator.workflow.TaskLifecycleService;
import com.agenticsdlc.orchestrator.workflow.WorkflowLifecycleService;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class RestartReconciliationService {

    private final WorkflowRunRepository workflowRepository;
    private final WorkflowTaskRepository taskRepository;
    private final TaskLifecycleService taskLifecycle;
    private final WorkflowLifecycleService workflowLifecycle;

    public RestartReconciliationService(WorkflowRunRepository workflowRepository,
                                        WorkflowTaskRepository taskRepository,
                                        TaskLifecycleService taskLifecycle,
                                        WorkflowLifecycleService workflowLifecycle) {
        this.workflowRepository = workflowRepository;
        this.taskRepository = taskRepository;
        this.taskLifecycle = taskLifecycle;
        this.workflowLifecycle = workflowLifecycle;
    }

    @PostConstruct
    @Transactional
    public void reconcileInterruptedTasks() {
        taskRepository.findAll().stream()
                .filter(task -> task.getStatus() == TaskStatus.RUNNING)
                .forEach(task -> taskLifecycle.transition(task, TaskStatus.INVALIDATED));

        workflowRepository.findAll().stream()
                .filter(workflow -> workflow.getStatus() == WorkflowStatus.RUNNING)
                .forEach(workflow -> workflowLifecycle.transition(workflow, WorkflowStatus.SAFE_STOPPED));
    }
}
