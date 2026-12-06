package com.agenticsdlc.orchestrator.controller;

import com.agenticsdlc.orchestrator.dto.CreateWorkflowRequest;
import com.agenticsdlc.orchestrator.dto.PageResponse;
import com.agenticsdlc.orchestrator.dto.WorkflowResponse;
import com.agenticsdlc.orchestrator.dto.WorkflowTaskResponse;
import com.agenticsdlc.orchestrator.service.WorkflowService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workflows")
public class WorkflowController {

    private final WorkflowService workflowService;

    public WorkflowController(WorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @PostMapping
    public ResponseEntity<WorkflowResponse> create(@Valid @RequestBody CreateWorkflowRequest request) {
        WorkflowResponse workflow = workflowService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{workflowId}")
                .buildAndExpand(workflow.id())
                .toUri();
        return ResponseEntity.created(location).body(workflow);
    }

    @GetMapping
    public PageResponse<WorkflowResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return workflowService.list(page, size);
    }

    @GetMapping("/{workflowId}")
    public WorkflowResponse get(@PathVariable UUID workflowId) {
        return workflowService.get(workflowId);
    }

    @GetMapping("/{workflowId}/tasks")
    public List<WorkflowTaskResponse> getTasks(@PathVariable UUID workflowId) {
        return workflowService.getTasks(workflowId);
    }
}
