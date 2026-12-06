package com.agenticsdlc.orchestrator.dto;

import com.agenticsdlc.orchestrator.model.ScenarioType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateWorkflowRequest(
        @Size(max = 255, message = "name must not exceed 255 characters")
        String name,
        @NotBlank(message = "originalRequirement is required")
        @Size(max = 10000, message = "originalRequirement must not exceed 10000 characters")
        String originalRequirement,
        ScenarioType scenarioType) {
}
