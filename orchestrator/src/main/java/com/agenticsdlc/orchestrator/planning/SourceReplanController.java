package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.governance.OperatorAccess;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
import java.util.function.Supplier;

@RestController
@RequestMapping("/api/v1/workflows/{id}/planning/source-replan")
public class SourceReplanController {
    private final SourceReplanService service;
    private final OperatorAccess access;
    public SourceReplanController(SourceReplanService service, OperatorAccess access){this.service=service;this.access=access;}
    @PostMapping public ResponseEntity<?> revise(@PathVariable UUID id,
            @RequestHeader(value="X-Operator-Token",required=false) String token,@RequestBody SourceReplanService.Request request){
        return authorized(token,()->service.revise(id,request));
    }
    @GetMapping public ResponseEntity<?> history(@PathVariable UUID id,
            @RequestHeader(value="X-Operator-Token",required=false) String token){return authorized(token,()->service.history(id));}
    private ResponseEntity<?> authorized(String token,Supplier<?> action){
        if(!access.configured())return ResponseEntity.status(503).build();
        if(!access.permits(token))return ResponseEntity.status(401).build();
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store").body(action.get());
    }
}
