package com.agenticsdlc.orchestrator.workflow.execution;

import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskType;

import java.util.List;
import java.util.UUID;

public record ExecutionPlan(UUID workflowId, int planVersion,
                            List<PlanTask> tasks, List<PlanDependency> dependencies) {
    public ExecutionPlan {
        if (workflowId == null) throw new IllegalArgumentException("Workflow identifier is required");
        if (planVersion <= 0) throw new IllegalArgumentException("Plan version must be positive");
        tasks = List.copyOf(tasks == null ? List.of() : tasks);
        dependencies = List.copyOf(dependencies == null ? List.of() : dependencies);
        if (tasks.isEmpty()) throw new IllegalArgumentException("Execution plan must contain at least one task");
    }

    public record PlanTask(UUID taskId, String taskName, String description,
                           TaskType taskType, RiskLevel riskLevel,
                           boolean approvalRequired, int maxRetries) {}

    public record PlanDependency(UUID taskId, UUID dependsOnTaskId) {}
}
