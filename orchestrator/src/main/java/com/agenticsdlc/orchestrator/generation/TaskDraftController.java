package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.governance.OperatorAccess;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/workflows/{id}/task-drafts")
public class TaskDraftController {
    private final OperatorAccess access;private final TaskDraftService service;
    public TaskDraftController(OperatorAccess access,TaskDraftService service){this.access=access;this.service=service;}
    private ResponseEntity<?> denied(String token){if(!access.configured())return ResponseEntity.status(503).build();if(!access.permits(token))return ResponseEntity.status(401).build();return null;}
    @PostMapping public ResponseEntity<?> start(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token,@RequestBody TaskDraftService.Start req){var d=denied(token);return d!=null?d:ResponseEntity.ok(service.start(id,req));}
    @PostMapping("/advance") public ResponseEntity<?> advance(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token,@RequestBody TaskDraftService.Advance req){var d=denied(token);return d!=null?d:ResponseEntity.ok(service.advance(id,req));}
    @PostMapping("/finalize") public ResponseEntity<?> finish(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token,@RequestBody TaskDraftService.Finish req){var d=denied(token);return d!=null?d:ResponseEntity.ok(service.finish(id,req));}
    @PostMapping("/stop") public ResponseEntity<?> stop(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token,@RequestParam UUID runId){var d=denied(token);return d!=null?d:ResponseEntity.ok(service.stop(id,runId));}
    @GetMapping public ResponseEntity<?> history(@PathVariable UUID id,@RequestHeader(value="X-Operator-Token",required=false) String token){var d=denied(token);return d!=null?d:ResponseEntity.ok(service.history(id));}
}
