package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.governance.OperatorAccess;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
import java.util.function.Supplier;

@RestController
@RequestMapping("/api/v1/workflows/{id}/evidence")
public class WorkflowEvidenceController {
    private final OperatorAccess access;
    private final WorkflowEvidenceService service;
    public WorkflowEvidenceController(OperatorAccess access,WorkflowEvidenceService service){this.access=access;this.service=service;}
    @GetMapping public ResponseEntity<?> report(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token){return authorized(token,()->service.report(id));}
    @PostMapping("/performance") public ResponseEntity<?> performance(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token,@RequestBody WorkflowEvidenceService.Submit request){return authorized(token,()->service.submit(id,request));}
    private ResponseEntity<?> authorized(String token,Supplier<?> action){if(!access.configured())return ResponseEntity.status(503).build();if(!access.permits(token))return ResponseEntity.status(401).build();return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store").body(action.get());}
}
