package com.agenticsdlc.orchestrator.workflow.execution;

import java.util.List;
import java.util.UUID;

public record ExecutionPlanResponse(UUID workflowId, int planVersion,
                                    List<ExecutionPlan.PlanTask> tasks,
                                    List<ExecutionPlan.PlanDependency> dependencies,
                                    List<UUID> topologicalOrder) {
}
