package com.agenticsdlc.orchestrator.workflow.scheduler;

import com.agenticsdlc.orchestrator.model.TaskStatus;
import com.agenticsdlc.orchestrator.model.WorkflowTask;
import com.agenticsdlc.orchestrator.model.TaskDependency;
import com.agenticsdlc.orchestrator.workflow.graph.DependencyGraph;
import com.agenticsdlc.orchestrator.workflow.graph.GraphDependency;
import com.agenticsdlc.orchestrator.workflow.graph.GraphTask;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class WorkflowExecutionContext {

    private final UUID workflowId;
    private final int planVersion;
    private final DependencyGraph graph;
    private final Map<UUID, WorkflowTask> tasks;
    private final Map<UUID, Integer> prerequisiteCounts;
    private final Map<UUID, Set<UUID>> upstream;
    private final ArrayDeque<UUID> ready = new ArrayDeque<>();
    private final Map<UUID, Map<String, String>> completedOutputs = new HashMap<>();
    private final Set<UUID> scheduled = new HashSet<>();

    WorkflowExecutionContext(UUID workflowId, int planVersion,
                             List<WorkflowTask> taskEntities,
                             List<TaskDependency> dependencies) {
        this.workflowId = workflowId;
        this.planVersion = planVersion;

        Map<UUID, WorkflowTask> taskMap = new HashMap<>();
        List<GraphTask> graphTasks = new java.util.ArrayList<>(taskEntities.size());
        for (WorkflowTask task : taskEntities) {
            taskMap.put(task.getId(), task);
            graphTasks.add(new GraphTask(workflowId, task.getId(), planVersion,
                    task.getTaskType(), task.getRiskLevel(), task.isApprovalRequired(), task.getMaxRetries()));
        }

        Map<UUID, Set<UUID>> upstreamMap = new HashMap<>();
        Map<UUID, Integer> counts = new HashMap<>();
        List<GraphDependency> graphDependencies = new java.util.ArrayList<>(dependencies.size());
        for (TaskDependency dependency : dependencies) {
            graphDependencies.add(new GraphDependency(workflowId, dependency.getTaskId(),
                    dependency.getDependsOnTaskId(), planVersion));
            upstreamMap.computeIfAbsent(dependency.getTaskId(), key -> new HashSet<>())
                    .add(dependency.getDependsOnTaskId());
            counts.put(dependency.getTaskId(), counts.getOrDefault(dependency.getTaskId(), 0) + 1);
        }

        this.tasks = Map.copyOf(taskMap);
        this.upstream = Map.copyOf(upstreamMap);
        this.prerequisiteCounts = new HashMap<>(counts);
        this.graph = DependencyGraph.of(graphTasks, graphDependencies, workflowId, planVersion);

        for (WorkflowTask task : taskEntities) {
            int remaining = prerequisiteCounts.getOrDefault(task.getId(), 0);
            if (remaining == 0 && (task.getStatus() == TaskStatus.PENDING
                    || task.getStatus() == TaskStatus.READY
                    || task.getStatus() == TaskStatus.RETRY_PENDING)) {
                ready.addLast(task.getId());
            }
        }
    }

    synchronized UUID pollReady() {
        while (!ready.isEmpty()) {
            UUID taskId = ready.removeFirst();
            if (scheduled.contains(taskId)) continue;
            WorkflowTask task = tasks.get(taskId);
            if (task == null) continue;
            if (task.getStatus() != TaskStatus.PENDING && task.getStatus() != TaskStatus.READY
                    && task.getStatus() != TaskStatus.RETRY_PENDING) continue;
            scheduled.add(taskId);
            return taskId;
        }
        return null;
    }

    synchronized void returnReady(UUID taskId) {
        scheduled.remove(taskId);
        WorkflowTask task = tasks.get(taskId);
        if (task != null) ready.addFirst(taskId);
    }

    synchronized void markRunning(UUID taskId) {
        scheduled.add(taskId);
    }

    synchronized List<UUID> markSucceeded(UUID taskId, Map<String, String> outputContext) {
        scheduled.remove(taskId);
        completedOutputs.put(taskId, Map.copyOf(outputContext));
        List<UUID> newlyReady = new java.util.ArrayList<>();
        for (UUID child : graph.downstreamOf(taskId)) {
            int remaining = prerequisiteCounts.getOrDefault(child, 0) - 1;
            prerequisiteCounts.put(child, remaining);
            if (remaining == 0) {
                WorkflowTask childTask = tasks.get(child);
                if (childTask != null && (childTask.getStatus() == TaskStatus.PENDING
                        || childTask.getStatus() == TaskStatus.READY
                        || childTask.getStatus() == TaskStatus.RETRY_PENDING)
                        && !scheduled.contains(child)) {
                    ready.addLast(child);
                    newlyReady.add(child);
                }
            }
        }
        return newlyReady;
    }

    synchronized List<UUID> markFailed(UUID taskId) {
        scheduled.remove(taskId);
        List<UUID> affected = graph.allDownstreamOf(taskId);
        List<UUID> blocked = new java.util.ArrayList<>(affected.size());
        blocked.add(taskId);
        blocked.addAll(affected);
        for (UUID affectedTaskId : blocked) {
            scheduled.remove(affectedTaskId);
            ready.remove(affectedTaskId);
        }
        return List.copyOf(new HashSet<>(blocked));
    }

    synchronized Map<String, String> upstreamOutputs(UUID taskId) {
        Map<String, String> outputs = new HashMap<>();
        for (UUID upstreamTaskId : upstream.getOrDefault(taskId, Set.of())) {
            if (completedOutputs.containsKey(upstreamTaskId)) {
                completedOutputs.get(upstreamTaskId).forEach((key, value) ->
                        outputs.put(upstreamTaskId + ":" + key, value));
            }
        }
        return Map.copyOf(outputs);
    }

    synchronized WorkflowTask task(UUID taskId) { return tasks.get(taskId); }
    UUID workflowId() { return workflowId; }
    int planVersion() { return planVersion; }
}
