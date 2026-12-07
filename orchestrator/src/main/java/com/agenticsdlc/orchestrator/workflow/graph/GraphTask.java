package com.agenticsdlc.orchestrator.workflow.graph;

import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskType;

import java.util.UUID;

public record GraphTask(UUID workflowId, UUID taskId, int planVersion, TaskType taskType,
                        RiskLevel riskLevel, boolean approvalRequired, int maxRetries) {
    public GraphTask {
        if (workflowId == null || taskId == null) throw new IllegalArgumentException("Task identifiers are required");
        if (planVersion <= 0) throw new IllegalArgumentException("Plan version must be positive");
        if (taskType == null || riskLevel == null) throw new IllegalArgumentException("Task type and risk level are required");
        if (maxRetries < 0 || maxRetries > 10) throw new IllegalArgumentException("Invalid maximum retry count");
    }
}
