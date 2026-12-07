package com.agenticsdlc.orchestrator.generation;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.agenticsdlc.orchestrator.generation.VerificationDag.*;

class VerificationDagTests {
    @Test void onlyIntegrityInitiallyReadyThenThreeParallelBranches() {
        var nodes=initial();assertEquals(List.of(Step.ARTIFACT_INTEGRITY),ready(nodes));
        nodes=replace(nodes,get(nodes,Step.ARTIFACT_INTEGRITY).running().finished(true,"hash matched"));
        assertEquals(List.of(Step.SECURITY_PROBE,Step.DOCUMENTATION_CHECK,Step.PERFORMANCE_EVIDENCE_CHECK),ready(nodes));
    }
    @Test void joinWaitsForEveryPredecessor() {
        var nodes=initial();for(var step:List.of(Step.ARTIFACT_INTEGRITY,Step.SECURITY_PROBE,Step.DOCUMENTATION_CHECK))nodes=replace(nodes,get(nodes,step).running().finished(true,"ok"));
        assertEquals(List.of(Step.PERFORMANCE_EVIDENCE_CHECK),ready(nodes));
        nodes=replace(nodes,get(nodes,Step.PERFORMANCE_EVIDENCE_CHECK).running().finished(true,"ok"));
        assertEquals(List.of(Step.VERIFICATION_JOIN),ready(nodes));
    }
    @Test void failedBranchBlocksJoinAndPreservesPassedEvidence() {
        var nodes=initial();for(var step:List.of(Step.ARTIFACT_INTEGRITY,Step.DOCUMENTATION_CHECK,Step.PERFORMANCE_EVIDENCE_CHECK))nodes=replace(nodes,get(nodes,step).running().finished(true,"ok"));
        nodes=replace(nodes,get(nodes,Step.SECURITY_PROBE).running().finished(false,"test failure"));
        assertTrue(ready(nodes).isEmpty());nodes=stop(nodes,"UPSTREAM_GATE_FAILED");
        assertEquals("BLOCKED",get(nodes,Step.VERIFICATION_JOIN).status());assertEquals("FAILED",get(nodes,Step.SECURITY_PROBE).status());assertEquals("PASSED",get(nodes,Step.DOCUMENTATION_CHECK).status());
    }
    @Test void restartInterruptsRunningAndBlocksPending() {
        var nodes=initial();nodes=replace(nodes,get(nodes,Step.ARTIFACT_INTEGRITY).running());nodes=stop(nodes,"APPLICATION_RESTART");
        assertEquals("INTERRUPTED",get(nodes,Step.ARTIFACT_INTEGRITY).status());assertTrue(nodes.stream().skip(1).allMatch(n->n.status().equals("BLOCKED")));assertTrue(ready(nodes).isEmpty());
    }
}
