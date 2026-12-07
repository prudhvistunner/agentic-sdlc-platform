package com.agenticsdlc.orchestrator.workflow.gates;

public record GateResult(boolean allowed, String reason) {
    public GateResult {
        if (!allowed && (reason == null || reason.isBlank())) {
            throw new IllegalArgumentException("Rejected gate requires a reason");
        }
    }

    public static GateResult allow() { return new GateResult(true, null); }
    public static GateResult reject(String reason) { return new GateResult(false, reason); }
}
