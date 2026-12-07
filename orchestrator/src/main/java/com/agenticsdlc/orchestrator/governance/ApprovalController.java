package com.agenticsdlc.orchestrator.governance;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
@RestController
@RequestMapping("/api/v1/workflows/{id}/approval")
public class ApprovalController {
    private final OperatorAccess access;
    private final PlanApprovalService service;
    public ApprovalController(OperatorAccess access, PlanApprovalService service){this.access=access;this.service=service;}
    @GetMapping public ResponseEntity<ApprovalReview> review(@PathVariable UUID id,
            @RequestHeader(value="X-Operator-Token",required=false) String token){
        if(!access.configured()) return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        if(!access.permits(token)) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(service.review(id));
    }
    @PostMapping public ResponseEntity<ApprovalReview> decide(@PathVariable UUID id,
            @RequestHeader(value="X-Operator-Token",required=false) String token,@Valid @RequestBody ApprovalRequest request){
        if(!access.configured()) return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        if(!access.permits(token)) return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        return ResponseEntity.ok(service.decide(id,request));
    }
}
