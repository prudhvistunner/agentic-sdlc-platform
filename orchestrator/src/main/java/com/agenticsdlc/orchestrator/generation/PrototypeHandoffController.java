package com.agenticsdlc.orchestrator.generation;
import com.agenticsdlc.orchestrator.governance.OperatorAccess;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;
import java.util.function.Supplier;
@RestController
@RequestMapping("/api/v1/workflows/{id}/handoff")
public class PrototypeHandoffController {
    private final OperatorAccess access;private final PrototypeHandoffService service;
    public PrototypeHandoffController(OperatorAccess access,PrototypeHandoffService service){this.access=access;this.service=service;}
    @GetMapping public ResponseEntity<?> history(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token){return authorized(token,()->service.history(id));}
    @GetMapping("/review") public ResponseEntity<?> review(@PathVariable UUID id,@RequestParam UUID verificationId,@RequestHeader(value="X-Operator-Token",required=false) String token){return authorized(token,()->service.review(id,verificationId));}
    @PostMapping public ResponseEntity<?> decide(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token,@RequestBody PrototypeHandoffService.Request request){return authorized(token,()->service.decide(id,request));}
    @GetMapping(value="/archive",produces="application/zip") public ResponseEntity<byte[]> archive(@PathVariable UUID id,@RequestParam UUID verificationId,@RequestHeader(value="X-Operator-Token",required=false) String token){
        if(!access.configured())return ResponseEntity.status(503).build();if(!access.permits(token))return ResponseEntity.status(401).build();
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store").header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=prototype-"+verificationId+".zip").contentType(MediaType.parseMediaType("application/zip")).body(service.archive(id,verificationId));
    }
    private ResponseEntity<?> authorized(String token,Supplier<?> action){if(!access.configured())return ResponseEntity.status(503).build();if(!access.permits(token))return ResponseEntity.status(401).build();return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store").body(action.get());}
}
