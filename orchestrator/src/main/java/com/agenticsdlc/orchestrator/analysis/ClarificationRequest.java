package com.agenticsdlc.orchestrator.analysis;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

public record ClarificationRequest(@Min(1) @Max(3) int requirementVersion,
        @NotEmpty @Size(max = 5) List<@NotBlank @Size(max = 600) String> answers) { }
