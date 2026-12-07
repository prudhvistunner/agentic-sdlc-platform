package com.agenticsdlc.orchestrator.analysis;

import com.agenticsdlc.orchestrator.ai.AiExecutionException;
import com.agenticsdlc.orchestrator.dto.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workflows/{workflowId}/requirements")
public class RequirementAnalysisController {
    private final RequirementAnalysisService service;
    private final RequirementAnalysisState state;
    public RequirementAnalysisController(RequirementAnalysisService service, RequirementAnalysisState state) {
        this.service = service;
        this.state = state;
    }
    @PostMapping("/analyze")
    public RequirementAnalysisResponse analyze(@PathVariable UUID workflowId) {
        return service.analyze(workflowId, null);
    }
    @PostMapping("/clarify")
    public RequirementAnalysisResponse clarify(@PathVariable UUID workflowId, @Valid @RequestBody ClarificationRequest request) {
        return service.analyze(workflowId, request);
    }
    @GetMapping("/analysis")
    public RequirementAnalysisResponse get(@PathVariable UUID workflowId) { return state.get(workflowId); }

    @ExceptionHandler(AiExecutionException.class)
    public ResponseEntity<ApiErrorResponse> aiFailure(AiExecutionException ex, HttpServletRequest request) {
        HttpStatus status = switch (ex.getCategory()) {
            case DISABLED, BUSY, QUOTA_OR_RATE_LIMIT, AUTHENTICATION, EXECUTABLE_UNAVAILABLE, INVALID_CONFIGURATION -> HttpStatus.SERVICE_UNAVAILABLE;
            case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            case INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.BAD_GATEWAY;
        };
        return ResponseEntity.status(status).body(new ApiErrorResponse(Instant.now(), status.value(),
                "AI analysis unavailable", ex.getMessage(), request.getRequestURI(), List.of()));
    }
}
