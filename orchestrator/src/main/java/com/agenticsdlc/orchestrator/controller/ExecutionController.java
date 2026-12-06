package com.agenticsdlc.orchestrator.controller;

import com.agenticsdlc.orchestrator.dto.ExecutionGraphResponse;
import com.agenticsdlc.orchestrator.exception.ResourceNotFoundException;
import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskType;
import com.agenticsdlc.orchestrator.model.WorkflowRun;
import com.agenticsdlc.orchestrator.repository.TaskDependencyRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowRunRepository;
import com.agenticsdlc.orchestrator.repository.WorkflowTaskRepository;
import com.agenticsdlc.orchestrator.workflow.execution.ExecutionPlan;
import com.agenticsdlc.orchestrator.workflow.execution.ExecutionPlanResponse;
import com.agenticsdlc.orchestrator.workflow.execution.ExecutionPlanService;
import com.agenticsdlc.orchestrator.workflow.graph.DependencyGraph;
import com.agenticsdlc.orchestrator.workflow.graph.GraphDependency;
import com.agenticsdlc.orchestrator.workflow.graph.GraphTask;
import com.agenticsdlc.orchestrator.workflow.scheduler.ExecutionProgressResponse;
import com.agenticsdlc.orchestrator.workflow.scheduler.ParallelTaskScheduler;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workflows")
public class ExecutionController {

    private final WorkflowRunRepository workflowRepository;
    private final WorkflowTaskRepository taskRepository;
    private final TaskDependencyRepository dependencyRepository;
    private final ExecutionPlanService planService;
    private final ParallelTaskScheduler scheduler;

    public ExecutionController(WorkflowRunRepository workflowRepository,
                               WorkflowTaskRepository taskRepository,
                               TaskDependencyRepository dependencyRepository,
                               ExecutionPlanService planService,
                               ParallelTaskScheduler scheduler) {
        this.workflowRepository = workflowRepository;
        this.taskRepository = taskRepository;
        this.dependencyRepository = dependencyRepository;
        this.planService = planService;
        this.scheduler = scheduler;
    }

    @GetMapping("/{workflowId}/execution/graph")
    public ExecutionGraphResponse graph(@PathVariable UUID workflowId) {
        WorkflowRun workflow = workflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));
        var tasks = taskRepository.findByWorkflowRunIdAndPlanVersion(workflowId, workflow.getPlanVersion());
        var dependencies = dependencyRepository.findByWorkflowRunIdAndPlanVersion(workflowId, workflow.getPlanVersion());

        List<GraphTask> graphTasks = tasks.stream().map(task -> new GraphTask(workflowId, task.getId(),
                task.getPlanVersion(), task.getTaskType(), task.getRiskLevel(),
                task.isApprovalRequired(), task.getMaxRetries())).toList();
        List<GraphDependency> graphDependencies = dependencies.stream().map(dependency ->
                new GraphDependency(workflowId, dependency.getTaskId(),
                        dependency.getDependsOnTaskId(), dependency.getPlanVersion())).toList();

        DependencyGraph graph = DependencyGraph.of(graphTasks, graphDependencies,
                workflowId, workflow.getPlanVersion());
        List<ExecutionGraphResponse.GraphNodeResponse> nodes = new ArrayList<>();
        for (var task : tasks) {
            nodes.add(new ExecutionGraphResponse.GraphNodeResponse(task.getId(), task.getTaskName(),
                    task.getTaskType().name(), task.getStatus().name()));
        }
        List<ExecutionGraphResponse.GraphEdgeResponse> edges = dependencies.stream()
                .map(dependency -> new ExecutionGraphResponse.GraphEdgeResponse(dependency.getTaskId(),
                        dependency.getDependsOnTaskId())).toList();
        return new ExecutionGraphResponse(workflowId, workflow.getPlanVersion(),
                List.copyOf(nodes), List.copyOf(edges), graph.topologicalOrder());
    }

    @PostMapping("/{workflowId}/execution/plan")
    public ResponseEntity<ExecutionPlanResponse> registerPlan(@PathVariable UUID workflowId,
                                                               @RequestBody ExecutionPlan plan) {
        if (!plan.workflowId().equals(workflowId)) {
            throw new com.agenticsdlc.orchestrator.exception.InvalidRequestException("Plan workflow identifier mismatch");
        }
        ExecutionPlanResponse response = planService.register(plan);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{workflowId}/execution/demo")
    public ResponseEntity<ExecutionProgressResponse> startDemo(@PathVariable UUID workflowId) {
        WorkflowRun workflow = workflowRepository.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow " + workflowId + " was not found"));

        UUID a = UUID.nameUUIDFromBytes((workflowId + "-A").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        UUID b = UUID.nameUUIDFromBytes((workflowId + "-B").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        UUID c = UUID.nameUUIDFromBytes((workflowId + "-C").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        UUID d = UUID.nameUUIDFromBytes((workflowId + "-D").getBytes(java.nio.charset.StandardCharsets.UTF_8));
        UUID e = UUID.nameUUIDFromBytes((workflowId + "-E").getBytes(java.nio.charset.StandardCharsets.UTF_8));

        ExecutionPlan plan = new ExecutionPlan(workflowId, workflow.getPlanVersion(), List.of(
                new ExecutionPlan.PlanTask(a, "A", "Synthetic root task", TaskType.REQUIREMENT_ANALYSIS, RiskLevel.LOW, false, 0),
                new ExecutionPlan.PlanTask(b, "B", "Synthetic sequential task", TaskType.TASK_PLANNING, RiskLevel.LOW, false, 0),
                new ExecutionPlan.PlanTask(c, "C", "Synthetic parallel branch", TaskType.TESTING, RiskLevel.LOW, false, 0),
                new ExecutionPlan.PlanTask(d, "D", "Synthetic parallel branch", TaskType.DOCUMENTATION, RiskLevel.LOW, false, 0),
                new ExecutionPlan.PlanTask(e, "E", "Synthetic join task", TaskType.RELEASE_READINESS, RiskLevel.LOW, false, 0)),
                List.of(new ExecutionPlan.PlanDependency(b, a), new ExecutionPlan.PlanDependency(c, b),
                        new ExecutionPlan.PlanDependency(d, b), new ExecutionPlan.PlanDependency(e, c),
                        new ExecutionPlan.PlanDependency(e, d)));

        planService.register(plan);
        boolean started = scheduler.start(workflowId);
        if (!started) return ResponseEntity.status(HttpStatus.CONFLICT).build();
        return ResponseEntity.accepted().body(scheduler.progress(workflowId));
    }

    @PostMapping("/{workflowId}/execution/cancel")
    public ResponseEntity<Void> cancel(@PathVariable UUID workflowId) {
        scheduler.cancel(workflowId);
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/{workflowId}/execution/progress")
    public ExecutionProgressResponse progress(@PathVariable UUID workflowId) {
        return scheduler.progress(workflowId);
    }
}
