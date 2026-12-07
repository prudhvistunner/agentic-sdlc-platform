package com.agenticsdlc.orchestrator.ai;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

public record AiResponse(UUID correlationId, String provider, String text,
                         Duration duration, int exitCode) {
    public AiResponse {
        Objects.requireNonNull(correlationId);
        Objects.requireNonNull(provider);
        Objects.requireNonNull(text);
        Objects.requireNonNull(duration);
        if (text.isBlank() || duration.isNegative() || exitCode != 0) {
            throw new IllegalArgumentException("Invalid successful AI response");
        }
    }

    @Override
    public String toString() {
        return "AiResponse[correlationId=" + correlationId + ", provider=" + provider
                + ", duration=" + duration + ", exitCode=" + exitCode + "]";
    }
}
