package com.agenticsdlc.orchestrator.dto;

import java.util.List;
import java.util.UUID;

public record ExecutionGraphResponse(UUID workflowId, int planVersion,
                                     List<GraphNodeResponse> tasks,
                                     List<GraphEdgeResponse> dependencies,
                                     List<UUID> topologicalOrder) {
    public record GraphNodeResponse(UUID taskId, String taskName, String taskType, String status) {}
    public record GraphEdgeResponse(UUID taskId, UUID dependsOnTaskId) {}
}
