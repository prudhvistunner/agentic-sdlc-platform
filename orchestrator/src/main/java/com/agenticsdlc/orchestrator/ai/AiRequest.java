package com.agenticsdlc.orchestrator.ai;

import java.util.Objects;
import java.util.UUID;

public record AiRequest(UUID correlationId, String prompt) {
    public AiRequest {
        Objects.requireNonNull(correlationId, "correlationId");
        if (prompt == null || prompt.isBlank()) {
            throw new IllegalArgumentException("Prompt must not be blank");
        }
    }

    @Override
    public String toString() {
        return "AiRequest[correlationId=" + correlationId + "]";
    }
}
