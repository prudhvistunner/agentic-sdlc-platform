package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.ai.AiExecutionException;
import com.agenticsdlc.orchestrator.dto.ApiErrorResponse;
import com.agenticsdlc.orchestrator.governance.OperatorAccess;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workflows/{workflowId}/planning")
public class PlanningController {
    private final PlanningService service;
    private final PlanningState state;
    private final OperatorAccess access;
    public PlanningController(PlanningService service, PlanningState state, OperatorAccess access) {
        this.service = service;
        this.state = state;
        this.access = access;
    }
    @PostMapping("/generate") public PlanningResponse generate(@PathVariable UUID workflowId) { return service.generate(workflowId); }
    @GetMapping public PlanningResponse get(@PathVariable UUID workflowId) { return state.get(workflowId); }
    @PostMapping("/retry") public ResponseEntity<?> retry(@PathVariable UUID workflowId,
            @RequestHeader(value="X-Operator-Token", required=false) String token,
            @RequestBody PlanningState.RetryRequest request) {
        if (!access.configured()) return ResponseEntity.status(503).build();
        if (!access.permits(token)) return ResponseEntity.status(401).build();
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(state.retry(workflowId, request));
    }
    @ExceptionHandler(AiExecutionException.class)
    public ResponseEntity<ApiErrorResponse> aiFailure(AiExecutionException ex, HttpServletRequest request) {
        HttpStatus status = switch (ex.getCategory()) {
            case DISABLED, BUSY, QUOTA_OR_RATE_LIMIT, AUTHENTICATION, EXECUTABLE_UNAVAILABLE, INVALID_CONFIGURATION -> HttpStatus.SERVICE_UNAVAILABLE;
            case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            case INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.BAD_GATEWAY;
        };
        return ResponseEntity.status(status).body(new ApiErrorResponse(Instant.now(), status.value(),
                "AI planning unavailable", ex.getMessage(), request.getRequestURI(), List.of()));
    }
}
