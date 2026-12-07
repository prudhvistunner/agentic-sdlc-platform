package com.agenticsdlc.orchestrator.workflow.scheduler;

import com.agenticsdlc.orchestrator.model.TaskStatus;

import java.util.Map;
import java.util.UUID;

public record ExecutionProgressResponse(UUID workflowId, int planVersion,
                                        Map<UUID, TaskStatus> taskStatuses,
                                        String workflowStatus) {
}
