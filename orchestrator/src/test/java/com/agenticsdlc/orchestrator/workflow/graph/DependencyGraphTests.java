package com.agenticsdlc.orchestrator.workflow.graph;

import com.agenticsdlc.orchestrator.model.RiskLevel;
import com.agenticsdlc.orchestrator.model.TaskType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DependencyGraphTests {

    @Test
    void supportsEmptySingleLinearDiamondDisconnectedAndParallelGraphs() {
        UUID workflow = UUID.randomUUID();
        DependencyGraph empty = DependencyGraph.of(List.of(), List.of(), workflow, 1);
        assertTrue(empty.topologicalOrder().isEmpty());

        UUID a = UUID.randomUUID();
        DependencyGraph single = DependencyGraph.of(List.of(task(workflow, a)), List.of(), workflow, 1);
        assertEquals(List.of(a), single.topologicalOrder());

        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();
        UUID e = UUID.randomUUID();
        List<GraphTask> diamond = List.of(task(workflow, a), task(workflow, b),
                task(workflow, c), task(workflow, d), task(workflow, e));
        List<GraphDependency> edges = List.of(
                edge(workflow, b, a), edge(workflow, c, b), edge(workflow, d, b),
                edge(workflow, e, c), edge(workflow, e, d));
        DependencyGraph graph = DependencyGraph.of(diamond, edges, workflow, 1);
        assertEquals(5, graph.taskCount());
        assertEquals(2, graph.downstreamOf(b).size());
        assertEquals(4, graph.allDownstreamOf(a).size());
        assertEquals(Set.of(c, d, e), new HashSet<>(graph.allDownstreamOf(b)));
    }

    @Test
    void rejectsDuplicateMissingSelfDuplicateEdgeAndCycles() {
        UUID workflow = UUID.randomUUID();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();

        assertThrows(IllegalArgumentException.class,
                () -> DependencyGraph.of(List.of(task(workflow, a), task(workflow, a)), List.of(), workflow, 1));
        assertThrows(IllegalArgumentException.class,
                () -> DependencyGraph.of(List.of(task(workflow, a)),
                        List.of(edge(workflow, a, UUID.randomUUID())), workflow, 1));
        assertThrows(IllegalArgumentException.class,
                () -> DependencyGraph.of(List.of(task(workflow, a)),
                        List.of(edge(workflow, a, a)), workflow, 1));
        assertThrows(IllegalArgumentException.class,
                () -> DependencyGraph.of(List.of(task(workflow, a), task(workflow, b)),
                        List.of(edge(workflow, b, a), edge(workflow, b, a)), workflow, 1));
        assertThrows(IllegalArgumentException.class,
                () -> DependencyGraph.of(List.of(task(workflow, a), task(workflow, b)),
                        List.of(edge(workflow, b, a), edge(workflow, a, b)), workflow, 1));
    }

    @Test
    void rejectsCrossWorkflowAndPlanMismatchAndSupportsDisconnectedRoots() {
        UUID workflow = UUID.randomUUID();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,
                () -> DependencyGraph.of(List.of(task(workflow, a), task(workflow, b)),
                        List.of(new GraphDependency(UUID.randomUUID(), b, a, 1)), workflow, 1));
        assertThrows(IllegalArgumentException.class,
                () -> DependencyGraph.of(List.of(task(workflow, a), task(workflow, b)),
                        List.of(new GraphDependency(workflow, b, a, 2)), workflow, 1));

        DependencyGraph disconnected = DependencyGraph.of(
                List.of(task(workflow, a), task(workflow, b)), List.of(), workflow, 1);
        assertEquals(2, disconnected.topologicalOrder().size());
    }

    @Test
    void transitiveTraversalIsUniqueAndUnknownTaskIsRejected() {
        UUID workflow = UUID.randomUUID();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        UUID d = UUID.randomUUID();

        DependencyGraph graph = DependencyGraph.of(
                List.of(task(workflow, a), task(workflow, b), task(workflow, c), task(workflow, d)),
                List.of(edge(workflow, b, a), edge(workflow, c, b), edge(workflow, d, b),
                        edge(workflow, d, c)),
                workflow, 1);

        List<UUID> affected = graph.allDownstreamOf(a);
        assertEquals(3, affected.size());
        assertEquals(3, new HashSet<>(affected).size());
        assertThrows(IllegalArgumentException.class, () -> graph.downstreamOf(UUID.randomUUID()));
        assertThrows(IllegalArgumentException.class, () -> graph.allDownstreamOf(UUID.randomUUID()));
    }

    @Test
    void largeHighFanOutGraphUsesLinearTraversal() {
        UUID workflow = UUID.randomUUID();
        UUID root = UUID.randomUUID();
        List<GraphTask> tasks = new ArrayList<>(10_000);
        List<GraphDependency> dependencies = new ArrayList<>(10_000);
        tasks.add(task(workflow, root));

        for (int index = 0; index < 9_999; index++) {
            UUID child = UUID.randomUUID();
            tasks.add(task(workflow, child));
            dependencies.add(edge(workflow, child, root));
        }

        DependencyGraph graph = DependencyGraph.of(tasks, dependencies, workflow, 1);

        assertEquals(10_000, graph.taskCount());
        assertEquals(9_999, graph.downstreamOf(root).size());
        assertEquals(9_999, graph.allDownstreamOf(root).size());
        assertEquals(10_000, graph.topologicalOrder().size());
    }

    private static GraphTask task(UUID workflow, UUID taskId) {
        return new GraphTask(workflow, taskId, 1, TaskType.TESTING, RiskLevel.LOW, false, 0);
    }

    private static GraphDependency edge(UUID workflow, UUID taskId, UUID dependsOn) {
        return new GraphDependency(workflow, taskId, dependsOn, 1);
    }
}
