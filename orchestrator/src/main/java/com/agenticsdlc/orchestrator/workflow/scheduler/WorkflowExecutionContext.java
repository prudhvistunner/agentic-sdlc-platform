package com.agenticsdlc.orchestrator.workflow.scheduler;

import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.workflow.contracts.ExecutionOutputCodec;
import com.agenticsdlc.orchestrator.workflow.graph.*;
import java.util.*;

final class WorkflowExecutionContext {
    record TaskSnapshot(UUID id, TaskType type, TaskStatus status, RiskLevel risk,
                        boolean approvalRequired, int attempts, int maxRetries) {}

    private final UUID workflowId;
    private final int planVersion;
    private final DependencyGraph graph;
    private final Map<UUID, TaskSnapshot> tasks = new HashMap<>();
    private final Map<UUID, Integer> remaining = new HashMap<>();
    private final Map<UUID, List<UUID>> upstream = new HashMap<>();
    private final ArrayDeque<UUID> ready = new ArrayDeque<>();
    private final Map<UUID, Map<String, String>> outputs = new HashMap<>();
    private final Set<UUID> scheduled = new HashSet<>();

    // The scheduler coordinator owns all mutations; workers receive immutable requests.
    WorkflowExecutionContext(UUID workflowId, int planVersion, List<WorkflowTask> entities,
                             List<TaskDependency> dependencies) {
        this.workflowId = workflowId;
        this.planVersion = planVersion;
        List<GraphTask> nodes = new ArrayList<>(entities.size());
        List<GraphDependency> edges = new ArrayList<>(dependencies.size());
        for (WorkflowTask task : entities) {
            nodes.add(new GraphTask(task.getWorkflowRunId(), task.getId(), task.getPlanVersion(),
                    task.getTaskType(), task.getRiskLevel(), task.isApprovalRequired(), task.getMaxRetries()));
            tasks.put(task.getId(), new TaskSnapshot(task.getId(), task.getTaskType(), task.getStatus(),
                    task.getRiskLevel(), task.isApprovalRequired(), task.getAttemptCount(), task.getMaxRetries()));
            if (task.getStatus() == TaskStatus.SUCCEEDED) {
                Map<String, String> output = ExecutionOutputCodec.decode(task.getOutputContext());
                if (output.isEmpty()) throw new IllegalArgumentException("Succeeded task has no output");
                outputs.put(task.getId(), output);
            }
        }
        for (TaskDependency edge : dependencies) {
            edges.add(new GraphDependency(edge.getWorkflowRunId(), edge.getTaskId(),
                    edge.getDependsOnTaskId(), edge.getPlanVersion()));
            upstream.computeIfAbsent(edge.getTaskId(), ignored -> new ArrayList<>()).add(edge.getDependsOnTaskId());
        }
        graph = DependencyGraph.of(nodes, edges, workflowId, planVersion);
        remaining.putAll(graph.inDegreeSnapshot());
        for (UUID completed : outputs.keySet()) {
            for (UUID child : graph.downstreamOf(completed)) remaining.merge(child, -1, Integer::sum);
        }
        for (UUID id : graph.taskIds()) {
            if (outputs.containsKey(id)) {
                if (remaining.get(id) != 0) throw new IllegalArgumentException("Succeeded task has incomplete prerequisites");
            } else if (remaining.get(id) == 0 && eligible(tasks.get(id))) ready.addLast(id);
        }
    }

    private boolean eligible(TaskSnapshot task) {
        return task.status() == TaskStatus.PENDING || task.status() == TaskStatus.READY
                || task.status() == TaskStatus.RETRY_PENDING;
    }

    boolean hasReady() { return !ready.isEmpty(); }
    UUID pollReady() {
        UUID id = ready.pollFirst();
        if (id != null && !scheduled.add(id)) throw new IllegalStateException("Task already scheduled");
        return id;
    }
    TaskSnapshot task(UUID id) { return tasks.get(id); }
    void markSucceeded(UUID id, Map<String, String> output) {
        if (!scheduled.remove(id) || outputs.putIfAbsent(id, Map.copyOf(output)) != null)
            throw new IllegalStateException("Unexpected task completion");
        for (UUID child : graph.downstreamOf(id)) {
            int count = remaining.merge(child, -1, Integer::sum);
            if (count == 0 && !outputs.containsKey(child) && eligible(tasks.get(child))) ready.addLast(child);
        }
    }
    boolean allSucceeded() { return !tasks.isEmpty() && outputs.size() == tasks.size(); }
    Map<String, String> upstreamOutputs(UUID id) {
        Map<String, String> result = new HashMap<>();
        for (UUID parent : upstream.getOrDefault(id, List.of())) {
            Map<String, String> output = outputs.get(parent);
            if (output == null) throw new IllegalStateException("Prerequisite output missing");
            output.forEach((key, value) -> result.put(parent + ":" + key, value));
        }
        return Map.copyOf(result);
    }
    UUID workflowId() { return workflowId; }
    int planVersion() { return planVersion; }
}
