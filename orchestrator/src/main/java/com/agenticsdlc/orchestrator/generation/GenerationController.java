package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.ai.AiExecutionException;
import com.agenticsdlc.orchestrator.dto.ApiErrorResponse;
import com.agenticsdlc.orchestrator.governance.OperatorAccess;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/workflows/{id}/generation")
public class GenerationController {
    private final OperatorAccess access;
    private final GenerationService service;
    private final GenerationState state;
    public GenerationController(OperatorAccess access,GenerationService service,GenerationState state){this.access=access;this.service=service;this.state=state;}
    @PostMapping public ResponseEntity<GenerationResponse> generate(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token){
        if(!access.configured()) return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        if(!access.permits(token)) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(service.generate(id));
    }
    @GetMapping public ResponseEntity<GenerationResponse> get(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token){
        if(!access.configured()) return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        if(!access.permits(token)) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(state.get(id));
    }
    @GetMapping(value="/archive",produces="application/zip") public ResponseEntity<byte[]> archive(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token){
        if(!access.configured()) return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        if(!access.permits(token)) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=generated-"+id+".zip")
                .header(HttpHeaders.CACHE_CONTROL,"no-store").contentType(MediaType.parseMediaType("application/zip")).body(state.archive(id));
    }
    @ExceptionHandler(AiExecutionException.class)
    public ResponseEntity<ApiErrorResponse> aiFailure(AiExecutionException ex,HttpServletRequest request){
        HttpStatus status=switch(ex.getCategory()){
            case DISABLED,BUSY,QUOTA_OR_RATE_LIMIT,AUTHENTICATION,EXECUTABLE_UNAVAILABLE,INVALID_CONFIGURATION -> HttpStatus.SERVICE_UNAVAILABLE;
            case TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            case INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.BAD_GATEWAY;
        };
        return ResponseEntity.status(status).body(new ApiErrorResponse(Instant.now(),status.value(),"AI generation unavailable",ex.getMessage(),request.getRequestURI(),List.of()));
    }
}
