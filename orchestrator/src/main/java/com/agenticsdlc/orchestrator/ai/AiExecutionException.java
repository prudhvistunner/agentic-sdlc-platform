package com.agenticsdlc.orchestrator.ai;

import java.util.UUID;

public final class AiExecutionException extends RuntimeException {
    private final AiFailureCategory category;
    private final UUID correlationId;
    private final Integer exitCode;
    private final String diagnosticCode;

    public AiExecutionException(AiFailureCategory category, UUID correlationId, Integer exitCode) {
        this(category, correlationId, exitCode, null);
    }

    public AiExecutionException(AiFailureCategory category, UUID correlationId, Integer exitCode, String diagnosticCode) {
        super("AI execution failed: " + category + " (correlationId=" + correlationId + ")"
                + (diagnosticCode == null ? "" : " [" + diagnosticCode + "]"));
        this.category = category;
        this.correlationId = correlationId;
        this.exitCode = exitCode;
        this.diagnosticCode = diagnosticCode;
    }

    public AiFailureCategory getCategory() { return category; }
    public UUID getCorrelationId() { return correlationId; }
    public String getDiagnosticCode() { return diagnosticCode; }
    public Integer getExitCode() { return exitCode; }
}
