package com.agenticsdlc.orchestrator.workflow.scheduler;

import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.workflow.contracts.ExecutionOutputCodec;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class WorkflowExecutionContextTests {
    @Test
    void reconstructsCommittedOutputsAndOnlySchedulesUnfinishedTasks() {
        UUID workflow = UUID.randomUUID(), rootId = UUID.randomUUID(), childId = UUID.randomUUID();
        WorkflowTask root = new WorkflowTask(rootId, workflow, "Root", "Root", TaskType.TESTING, RiskLevel.LOW, false, 0, 1);
        WorkflowTask child = new WorkflowTask(childId, workflow, "Child", "Child", TaskType.DOCUMENTATION, RiskLevel.LOW, false, 0, 1);
        Instant now = Instant.now();
        root.transitionTo(TaskStatus.READY, now);
        root.transitionTo(TaskStatus.RUNNING, now);
        root.setOutputContext(ExecutionOutputCodec.encode(Map.of("value", "line one\nline two")));
        root.transitionTo(TaskStatus.SUCCEEDED, now);
        var context = new WorkflowExecutionContext(workflow, 1, List.of(root, child), List.of(new TaskDependency(workflow, childId, rootId, 1)));
        assertEquals(childId, context.pollReady());
        assertEquals(Map.of(rootId + ":value", "line one\nline two"), context.upstreamOutputs(childId));
        assertNull(context.pollReady());
        assertFalse(context.allSucceeded());
        context.markSucceeded(childId, Map.of("output", "ok"));
        assertTrue(context.allSucceeded());
    }
}
