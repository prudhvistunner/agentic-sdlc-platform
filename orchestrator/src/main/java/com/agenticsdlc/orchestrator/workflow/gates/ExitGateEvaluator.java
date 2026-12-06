package com.agenticsdlc.orchestrator.workflow.gates;

import com.agenticsdlc.orchestrator.workflow.contracts.ExecutionOutcome;
import com.agenticsdlc.orchestrator.workflow.contracts.TaskExecutionResult;

public final class ExitGateEvaluator {

    public GateResult evaluate(TaskExecutionResult result, int activePlanVersion) {
        if (result == null) return GateResult.reject("Execution result is required");
        if (result.planVersion() != activePlanVersion) return GateResult.reject("Execution result belongs to an outdated plan");
        if (result.outcome() != ExecutionOutcome.SUCCEEDED) return GateResult.reject("Execution did not succeed");
        if (result.outputContext() == null || result.outputContext().isEmpty()) {
            return GateResult.reject("Successful execution requires output context");
        }
        return GateResult.allow();
    }
}
