package com.agenticsdlc.orchestrator.generation;
import com.agenticsdlc.orchestrator.governance.OperatorAccess;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
import java.util.function.Supplier;

@RestController
@RequestMapping("/api/v1/workflows/{id}/validation")
public class BuildValidationController {
    private final OperatorAccess access;private final BuildValidationService service;
    public BuildValidationController(OperatorAccess access,BuildValidationService service){this.access=access;this.service=service;}
    @GetMapping("/review") public ResponseEntity<?> review(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token){return authorized(token,()->service.review(id));}
    @GetMapping public ResponseEntity<?> history(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token){return authorized(token,()->service.history(id));}
    @PostMapping public ResponseEntity<?> validate(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token,@RequestBody BuildValidationService.Request request){return authorized(token,()->service.execute(id,request));}
    private ResponseEntity<?> authorized(String token,Supplier<?> action){if(!access.configured())return ResponseEntity.status(503).build();if(!access.permits(token))return ResponseEntity.status(401).build();return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store").body(action.get());}
}
