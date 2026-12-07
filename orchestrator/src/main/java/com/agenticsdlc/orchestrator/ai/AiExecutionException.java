package com.agenticsdlc.orchestrator.ai;

import java.util.UUID;

public final class AiExecutionException extends RuntimeException {
    private final AiFailureCategory category;
    private final UUID correlationId;
    private final Integer exitCode;

    public AiExecutionException(AiFailureCategory category, UUID correlationId, Integer exitCode) {
        super("AI execution failed: " + category + " (correlationId=" + correlationId + ")");
        this.category = category;
        this.correlationId = correlationId;
        this.exitCode = exitCode;
    }

    public AiFailureCategory getCategory() { return category; }
    public UUID getCorrelationId() { return correlationId; }
    public Integer getExitCode() { return exitCode; }
}
