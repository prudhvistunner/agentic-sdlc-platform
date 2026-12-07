package com.agenticsdlc.orchestrator.workflow.contracts;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@Component
public class SyntheticTaskExecutor implements TaskExecutor {

    @Override
    public TaskExecutionResult execute(TaskExecutionRequest request) {
        Instant started = Instant.now();
        if (request.taskType() == com.agenticsdlc.orchestrator.model.TaskType.TESTING
                && request.requirementContext().startsWith("[synthetic-failure]")) {
            return new TaskExecutionResult(request.workflowId(), request.taskId(), request.planVersion(),
                    request.attemptNumber(), ExecutionOutcome.FAILED, Map.of(), FailureCategory.EXECUTION,
                    "Controlled synthetic failure", started, Instant.now(), List.of());
        }
        Map<String, String> output = Map.of("syntheticOutput", "completed:" + request.taskId());
        return new TaskExecutionResult(request.workflowId(), request.taskId(), request.planVersion(),
                request.attemptNumber(), ExecutionOutcome.SUCCEEDED, output, FailureCategory.NONE,
                null, started, Instant.now(), List.of("synthetic://" + request.taskId()));
    }
}
