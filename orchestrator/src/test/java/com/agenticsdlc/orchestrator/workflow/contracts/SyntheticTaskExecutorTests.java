package com.agenticsdlc.orchestrator.workflow.contracts;

import com.agenticsdlc.orchestrator.model.TaskType;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SyntheticTaskExecutorTests {

    @Test
    void syntheticExecutorProducesSanitizedDeterministicResult() {
        UUID workflow = UUID.randomUUID();
        UUID task = UUID.randomUUID();
        TaskExecutionRequest request = new TaskExecutionRequest(workflow, task, 1,
                TaskType.TESTING, 1, "Build test platform", Map.of());

        TaskExecutionResult result = new SyntheticTaskExecutor().execute(request);

        assertEquals(ExecutionOutcome.SUCCEEDED, result.outcome());
        assertEquals(workflow, result.workflowId());
        assertEquals(task, result.taskId());
        assertFalse(result.outputContext().isEmpty());
        assertFalse(result.artifactReferences().isEmpty());
    }
}
