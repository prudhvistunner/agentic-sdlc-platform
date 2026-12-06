package com.agenticsdlc.orchestrator.workflow.execution;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.exception.ResourceNotFoundException;
import com.agenticsdlc.orchestrator.model.TaskDependency;
import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import com.agenticsdlc.orchestrator.repository.TaskDependencyRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import com.agenticsdlc.orchestrator.workflow.graph.DependencyGraph;
import com.agenticsdlc.orchestrator.workflow.graph.GraphDependency;
import com.agenticsdlc.orchestrator.workflow.graph.GraphTask;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class ExecutionPlanService {

    private final WorkflowRunRepository workflowRepository;
    private final WorkflowTaskRepository taskRepository;
    private final TaskDependencyRepository dependencyRepository;

    @PersistenceContext
    private EntityManager entityManager;

    public ExecutionPlanService(WorkflowRunRepository workflowRepository,
                                WorkflowTaskRepository taskRepository,
                                TaskDependencyRepository dependencyRepository) {
        this.workflowRepository = workflowRepository;
        this.taskRepository = taskRepository;
        this.dependencyRepository = dependencyRepository;
    }

    @Transactional
    public ExecutionPlanResponse register(ExecutionPlan plan) {
        if (plan == null) throw new InvalidRequestException("Execution plan is required");
        WorkflowRun workflow = workflowRepository.findById(plan.workflowId())
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + plan.workflowId() + " was not found"));
        if (workflow.getStatus() == WorkflowStatus.RUNNING || workflow.getStatus() == WorkflowStatus.VALIDATING
                || workflow.getStatus() == WorkflowStatus.ROLLING_BACK) {
            throw new InvalidRequestException("Plan mutation is not allowed while execution is active");
        }
        if (plan.planVersion() != workflow.getPlanVersion()) {
            throw new InvalidRequestException("Execution plan version does not match the active plan");
        }

        Set<UUID> taskIds = new HashSet<>();
        List<GraphTask> graphTasks = new ArrayList<>();
        for (ExecutionPlan.PlanTask task : plan.tasks()) {
            if (task.taskId() == null || task.taskName() == null || task.taskName().isBlank()) {
                throw new InvalidRequestException("Plan task identifiers and names are required");
            }
            if (!taskIds.add(task.taskId())) throw new InvalidRequestException("Duplicate plan task identifier");
            graphTasks.add(new GraphTask(plan.workflowId(), task.taskId(), plan.planVersion(),
                    task.taskType(), task.riskLevel(), task.approvalRequired(), task.maxRetries()));
        }

        List<GraphDependency> graphDependencies = new ArrayList<>();
        for (ExecutionPlan.PlanDependency dependency : plan.dependencies()) {
            graphDependencies.add(new GraphDependency(plan.workflowId(), dependency.taskId(),
                    dependency.dependsOnTaskId(), plan.planVersion()));
        }
        DependencyGraph graph = DependencyGraph.of(graphTasks, graphDependencies,
                plan.workflowId(), plan.planVersion());

        for (ExecutionPlan.PlanTask planTask : plan.tasks()) {
            var existing = taskRepository.findById(planTask.taskId());
            if (existing.isPresent()) {
                WorkflowTask task = existing.get();
                if (!task.getWorkflowRunId().equals(plan.workflowId())
                        || task.getPlanVersion() != plan.planVersion()) {
                    throw new InvalidRequestException("Plan task belongs to a different workflow or plan");
                }
                if (!task.getTaskName().equals(planTask.taskName())
                        || task.getTaskType() != planTask.taskType()
                        || task.getRiskLevel() != planTask.riskLevel()
                        || task.isApprovalRequired() != planTask.approvalRequired()
                        || task.getMaxRetries() != planTask.maxRetries()) {
                    throw new InvalidRequestException("Conflicting existing task identity");
                }
            } else {
                WorkflowTask task = new WorkflowTask(planTask.taskId(), plan.workflowId(), planTask.taskName(),
                        planTask.description(), planTask.taskType(), planTask.riskLevel(),
                        planTask.approvalRequired(), planTask.maxRetries(), plan.planVersion());
                entityManager.persist(task);
            }
        }

        for (ExecutionPlan.PlanDependency dependency : plan.dependencies()) {
            if (!dependencyRepository.existsByWorkflowRunIdAndTaskIdAndDependsOnTaskIdAndPlanVersion(
                    plan.workflowId(), dependency.taskId(), dependency.dependsOnTaskId(), plan.planVersion())) {
                dependencyRepository.save(new TaskDependency(plan.workflowId(), dependency.taskId(),
                        dependency.dependsOnTaskId(), plan.planVersion()));
            }
        }

        return new ExecutionPlanResponse(plan.workflowId(), plan.planVersion(),
                List.copyOf(plan.tasks()), List.copyOf(plan.dependencies()), graph.topologicalOrder());
    }
}
