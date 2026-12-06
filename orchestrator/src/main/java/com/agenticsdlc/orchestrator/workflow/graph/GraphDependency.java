package com.agenticsdlc.orchestrator.workflow.graph;

import java.util.UUID;

public record GraphDependency(UUID workflowId, UUID taskId, UUID dependsOnTaskId, int planVersion) {
    public GraphDependency {
        if (workflowId == null || taskId == null || dependsOnTaskId == null) {
            throw new IllegalArgumentException("Dependency identifiers are required");
        }
        if (planVersion <= 0) throw new IllegalArgumentException("Plan version must be positive");
    }
}
