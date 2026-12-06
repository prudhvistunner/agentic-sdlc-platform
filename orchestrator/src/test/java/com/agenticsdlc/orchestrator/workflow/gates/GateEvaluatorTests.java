package com.agenticsdlc.orchestrator.workflow.gates;

import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowStatus;
import com.agenticsdlc.orchestrator.workflow.contracts.ExecutionOutcome;
import com.agenticsdlc.orchestrator.workflow.contracts.FailureCategory;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutionResult;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateEvaluatorTests {

    @Test
    void entryGateRejectsApprovalHighRiskAndInvalidPrerequisites() {
        EntryGateEvaluator gates = new EntryGateEvaluator();
        assertFalse(gates.evaluate(WorkflowStatus.RUNNING, TaskStatus.READY, false,
                0, 0, false, RiskLevel.LOW).allowed());
        assertFalse(gates.evaluate(WorkflowStatus.RUNNING, TaskStatus.READY, true,
                0, 0, true, RiskLevel.LOW).allowed());
        assertFalse(gates.evaluate(WorkflowStatus.RUNNING, TaskStatus.READY, true,
                0, 0, false, RiskLevel.HIGH).allowed());
        assertFalse(gates.evaluate(WorkflowStatus.RUNNING, TaskStatus.READY, true,
                0, 0, false, RiskLevel.MEDIUM).allowed());
        assertTrue(gates.evaluate(WorkflowStatus.RUNNING, TaskStatus.READY, true,
                0, 0, false, RiskLevel.LOW).allowed());
    }

    @Test
    void exitGateRejectsOutdatedFailureAndMissingOutput() {
        ExitGateEvaluator gates = new ExitGateEvaluator();
        UUID workflow = UUID.randomUUID();
        UUID task = UUID.randomUUID();
        Instant now = Instant.now();

        TaskExecutionResult valid = new TaskExecutionResult(workflow, task, 1, 1,
                ExecutionOutcome.SUCCEEDED, Map.of("output", "ok"), FailureCategory.NONE,
                null, now, now, List.of("artifact://one"));
        assertTrue(gates.evaluate(valid, 1).allowed());
        assertFalse(gates.evaluate(valid, 2).allowed());

        TaskExecutionResult failed = new TaskExecutionResult(workflow, task, 1, 1,
                ExecutionOutcome.FAILED, Map.of(), FailureCategory.EXECUTION,
                "failed", now, now, List.of());
        assertFalse(gates.evaluate(failed, 1).allowed());
    }
}
