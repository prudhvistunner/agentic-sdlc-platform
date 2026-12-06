package com.agenticsdlc.orchestrator.workflow.graph;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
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
        this.tasks = Map.copyOf(tasks);

        Map<UUID, List<UUID>> immutableDownstream = new HashMap<>(downstream.size());
        downstream.forEach((taskId, children) ->
                immutableDownstream.put(taskId, List.copyOf(children)));
        this.downstream = Collections.unmodifiableMap(immutableDownstream);
        this.inDegree = Map.copyOf(inDegree);
    }

    public static DependencyGraph of(List<GraphTask> taskNodes, List<GraphDependency> dependencies,
                                     UUID workflowId, int planVersion) {
        Map<UUID, GraphTask> tasks = new HashMap<>();
        Map<UUID, List<UUID>> downstream = new HashMap<>();
        Map<UUID, Integer> inDegree = new HashMap<>();
        Set<DependencyPair> dependencyPairs = new HashSet<>();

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
            DependencyPair pair = new DependencyPair(dependency.taskId(), dependency.dependsOnTaskId());
            if (!dependencyPairs.add(pair)) throw new IllegalArgumentException("Duplicate dependency edge");

            downstream.get(dependency.dependsOnTaskId()).add(dependency.taskId());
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

    public Map<UUID, GraphTask> taskSnapshot() { return tasks; }
    public Map<UUID, List<UUID>> downstreamSnapshot() { return downstream; }
    public Map<UUID, Integer> inDegreeSnapshot() { return inDegree; }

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
        return downstream.get(taskId);
    }

    public List<UUID> allDownstreamOf(UUID taskId) {
        if (!tasks.containsKey(taskId)) throw new IllegalArgumentException("Unknown task identifier");

        ArrayDeque<UUID> queue = new ArrayDeque<>(downstream.get(taskId));
        HashSet<UUID> visited = new HashSet<>();
        visited.add(taskId);
        List<UUID> affected = new ArrayList<>();

        while (!queue.isEmpty()) {
            UUID affectedTaskId = queue.removeFirst();
            if (!visited.add(affectedTaskId)) continue;
            affected.add(affectedTaskId);
            for (UUID child : downstream.get(affectedTaskId)) {
                if (!visited.contains(child)) queue.addLast(child);
            }
        }
        return Collections.unmodifiableList(affected);
    }

    public Set<UUID> taskIds() { return tasks.keySet(); }
    public int taskCount() { return tasks.size(); }

    private record DependencyPair(UUID taskId, UUID dependsOnTaskId) {}

}
