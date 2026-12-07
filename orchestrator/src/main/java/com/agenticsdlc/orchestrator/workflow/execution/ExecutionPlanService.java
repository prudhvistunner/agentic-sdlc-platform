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
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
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
        WorkflowRun workflow = workflowRepository.findWithLockById(plan.workflowId())
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + plan.workflowId() + " was not found"));
        // Real requirement analysis is a separate path until governed AI planning is implemented.
        if (workflow.getStatus() == WorkflowStatus.ANALYZING || workflow.getStatus() == WorkflowStatus.AWAITING_CLARIFICATION
                || entityManager.createQuery("select count(a) from RequirementAnalysisAttempt a where a.workflowId = :id", Long.class)
                    .setParameter("id", workflow.getId()).getSingleResult() > 0) {
            throw new com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException(
                    "Synthetic plan registration is not allowed for an AI analysis workflow");
        }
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

        Map<UUID, ExecutionPlan.PlanTask> submittedTasks = new HashMap<>();
        for (ExecutionPlan.PlanTask planTask : plan.tasks()) {
            submittedTasks.put(planTask.taskId(), planTask);
        }

        List<WorkflowTask> existingTasks = taskRepository.findByWorkflowRunIdAndPlanVersion(
                plan.workflowId(), plan.planVersion());
        if (!existingTasks.isEmpty()) {
            if (existingTasks.size() != submittedTasks.size()) {
                throw new InvalidRequestException("Plan task set conflicts with the registered plan version");
            }
            for (WorkflowTask existing : existingTasks) {
                ExecutionPlan.PlanTask submitted = submittedTasks.get(existing.getId());
                if (submitted == null
                        || !existing.getTaskName().equals(submitted.taskName())
                        || !Objects.equals(existing.getDescription(), submitted.description())
                        || existing.getTaskType() != submitted.taskType()
                        || existing.getRiskLevel() != submitted.riskLevel()
                        || existing.isApprovalRequired() != submitted.approvalRequired()
                        || existing.getMaxRetries() != submitted.maxRetries()) {
                    throw new InvalidRequestException("Conflicting existing task definition");
                }
            }
        } else {
            for (ExecutionPlan.PlanTask planTask : plan.tasks()) {
                WorkflowTask task = new WorkflowTask(planTask.taskId(), plan.workflowId(), planTask.taskName(),
                        planTask.description(), planTask.taskType(), planTask.riskLevel(),
                        planTask.approvalRequired(), planTask.maxRetries(), plan.planVersion());
                entityManager.persist(task);
            }
        }

        Set<TaskDependencyKey> submittedDependencies = new HashSet<>();
        for (ExecutionPlan.PlanDependency dependency : plan.dependencies()) {
            submittedDependencies.add(new TaskDependencyKey(dependency.taskId(), dependency.dependsOnTaskId()));
        }
        List<TaskDependency> existingDependencies = dependencyRepository.findByWorkflowRunIdAndPlanVersion(
                plan.workflowId(), plan.planVersion());
        Set<TaskDependencyKey> registeredDependencies = new HashSet<>();
        for (TaskDependency dependency : existingDependencies) {
            registeredDependencies.add(new TaskDependencyKey(dependency.getTaskId(), dependency.getDependsOnTaskId()));
        }
        if (!existingTasks.isEmpty() && !registeredDependencies.equals(submittedDependencies)) {
            throw new InvalidRequestException("Plan dependency set conflicts with the registered plan version");
        }

        if (existingDependencies.isEmpty() && existingTasks.isEmpty()) {
            for (ExecutionPlan.PlanDependency dependency : plan.dependencies()) {
                dependencyRepository.save(new TaskDependency(plan.workflowId(), dependency.taskId(),
                        dependency.dependsOnTaskId(), plan.planVersion()));
            }
        }

        return new ExecutionPlanResponse(plan.workflowId(), plan.planVersion(),
                List.copyOf(plan.tasks()), List.copyOf(plan.dependencies()), graph.topologicalOrder());
    }

    private record TaskDependencyKey(UUID taskId, UUID dependsOnTaskId) {}
}
