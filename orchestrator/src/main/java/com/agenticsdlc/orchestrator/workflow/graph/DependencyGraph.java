package com.agenticsdlc.orchestrator.workflow.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class DependencyGraph {
    private final Map<UUID, GraphTask> tasks;
    private final Map<UUID, List<UUID>> downstream;
    private final Map<UUID, Integer> inDegree;

    private DependencyGraph(Map<UUID, GraphTask> tasks, Map<UUID, List<UUID>> downstream,
                            Map<UUID, Integer> inDegree) {
        this.tasks = copyTaskMap(tasks);
        this.downstream = copyAdjacency(downstream);
        this.inDegree = Map.copyOf(inDegree);
    }

    public static DependencyGraph of(List<GraphTask> taskNodes, List<GraphDependency> dependencies,
                                     UUID workflowId, int planVersion) {
        Map<UUID, GraphTask> tasks = new HashMap<>();
        Map<UUID, List<UUID>> downstream = new HashMap<>();
        Map<UUID, Integer> inDegree = new HashMap<>();

        for (GraphTask task : taskNodes) {
            if (task == null || task.workflowId() == null || task.taskId() == null) {
                throw new IllegalArgumentException("Graph task identifiers are required");
            }
            if (!task.workflowId().equals(workflowId) || task.planVersion() != planVersion) {
                throw new IllegalArgumentException("Graph task belongs to a different workflow or plan");
            }
            if (tasks.putIfAbsent(task.taskId(), task) != null) {
                throw new IllegalArgumentException("Duplicate task identifier: " + task.taskId());
            }
            downstream.put(task.taskId(), new ArrayList<>());
            inDegree.put(task.taskId(), 0);
        }

        for (GraphDependency dependency : dependencies) {
            if (dependency == null) throw new IllegalArgumentException("Dependency is required");
            if (!dependency.workflowId().equals(workflowId) || dependency.planVersion() != planVersion) {
                throw new IllegalArgumentException("Dependency belongs to a different workflow or plan");
            }
            if (dependency.taskId().equals(dependency.dependsOnTaskId())) {
                throw new IllegalArgumentException("A task cannot depend on itself");
            }
            if (!tasks.containsKey(dependency.taskId()) || !tasks.containsKey(dependency.dependsOnTaskId())) {
                throw new IllegalArgumentException("Dependency references a missing task");
            }
            List<UUID> children = downstream.get(dependency.dependsOnTaskId());
            if (children.contains(dependency.taskId())) throw new IllegalArgumentException("Duplicate dependency edge");
            children.add(dependency.taskId());
            inDegree.put(dependency.taskId(), inDegree.get(dependency.taskId()) + 1);
        }

        ArrayDeque<UUID> ready = new ArrayDeque<>();
        Map<UUID, Integer> remaining = new HashMap<>(inDegree);
        for (Map.Entry<UUID, Integer> entry : remaining.entrySet()) {
            if (entry.getValue() == 0) ready.add(entry.getKey());
        }
        int visited = 0;
        while (!ready.isEmpty()) {
            UUID taskId = ready.removeFirst();
            visited++;
            for (UUID child : downstream.get(taskId)) {
                int next = remaining.get(child) - 1;
                remaining.put(child, next);
                if (next == 0) ready.addLast(child);
            }
        }
        if (visited != tasks.size()) throw new IllegalArgumentException("Dependency graph contains a cycle");
        return new DependencyGraph(tasks, downstream, inDegree);
    }

    public Map<UUID, GraphTask> taskSnapshot() { return copyTaskMap(tasks); }
    public Map<UUID, List<UUID>> downstreamSnapshot() { return copyAdjacency(downstream); }
    public Map<UUID, Integer> inDegreeSnapshot() { return Map.copyOf(inDegree); }

    public List<UUID> topologicalOrder() {
        ArrayDeque<UUID> ready = new ArrayDeque<>();
        Map<UUID, Integer> remaining = new HashMap<>(inDegree);
        for (Map.Entry<UUID, Integer> entry : remaining.entrySet()) if (entry.getValue() == 0) ready.add(entry.getKey());
        List<UUID> result = new ArrayList<>(tasks.size());
        while (!ready.isEmpty()) {
            UUID taskId = ready.removeFirst();
            result.add(taskId);
            for (UUID child : downstream.get(taskId)) {
                int next = remaining.get(child) - 1;
                remaining.put(child, next);
                if (next == 0) ready.addLast(child);
            }
        }
        return Collections.unmodifiableList(result);
    }

    public List<UUID> downstreamOf(UUID taskId) {
        if (!tasks.containsKey(taskId)) throw new IllegalArgumentException("Unknown task identifier");
        return List.copyOf(downstream.get(taskId));
    }

    public Set<UUID> taskIds() { return Collections.unmodifiableSet(tasks.keySet()); }
    public int taskCount() { return tasks.size(); }

    private static Map<UUID, GraphTask> copyTaskMap(Map<UUID, GraphTask> source) { return Map.copyOf(new HashMap<>(source)); }
    private static Map<UUID, List<UUID>> copyAdjacency(Map<UUID, List<UUID>> source) {
        Map<UUID, List<UUID>> copy = new HashMap<>();
        source.forEach((key, value) -> copy.put(key, List.copyOf(value)));
        return Collections.unmodifiableMap(copy);
    }

}
