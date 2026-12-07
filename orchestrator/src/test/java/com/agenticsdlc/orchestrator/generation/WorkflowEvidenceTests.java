package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class WorkflowEvidenceTests {
    private static final String TRANSCRIPT="""
            requests=6000 completed=6000
            statuses={302=5700, 404=300}
            p50=3.00 ms p95=5.00 ms p99=7.00 ms max=90.00 ms
            unexpected responses=0
            redirect-only p95=5.10 ms
            p95 and response correctness target: MET
            """;
    @Test void parsesExpectedMixedWorkload() {
        var r=EvidenceTranscript.parse(TRANSCRIPT,100,60);
        assertEquals(5700,r.redirects()); assertEquals(300,r.notFound());
        assertTrue(r.mixedPassed(100000,100,60));
        assertFalse(r.mixedPassed(99999,100,60));
    }
    @Test void rejectsInconsistentEvidence() {
        assertThrows(InvalidRequestException.class,()->EvidenceTranscript.parse(TRANSCRIPT.replace("404=300","404=301"),100,60));
        assertThrows(InvalidRequestException.class,()->EvidenceTranscript.parse(TRANSCRIPT,101,60));
        assertThrows(InvalidRequestException.class,()->EvidenceTranscript.parse(TRANSCRIPT.replace("unexpected responses=0","unexpected responses=1"),100,60));
        assertThrows(InvalidRequestException.class,()->EvidenceTranscript.parse(TRANSCRIPT.replace("target: MET","target: NOT MET"),100,60));
    }
    @Test void doesNotTreatLatencyFailureAsPass() {
        var r=EvidenceTranscript.parse(TRANSCRIPT.replace("max=90.00","max=150.00").replace("p95=5.10","p95=110.00").replace("target: MET","target: NOT MET"),100,60);
        assertFalse(r.mixedPassed(100000,100,60));
    }
    @Test void computesRecoveryWithoutInventingWorkflowCompletion() {
        Instant start=Instant.parse("2026-01-01T00:00:00Z"); UUID id=UUID.randomUUID();
        var fail=new BuildValidationAttempt(); fail.id=UUID.randomUUID();fail.generationId=id;fail.status="FAILED";fail.completedAt=start.plusSeconds(1);
        var pass=new BuildValidationAttempt();pass.id=UUID.randomUUID();pass.generationId=id;pass.status="PASSED";pass.completedAt=start.plusSeconds(4);
        var events=List.of(new WorkflowEvidenceService.Event("MAVEN_VALIDATION",fail.id,1,1,"FAILED",start,fail.completedAt,1000L,"MAVEN_EXIT"),
                new WorkflowEvidenceService.Event("MAVEN_VALIDATION",pass.id,1,1,"PASSED",start.plusSeconds(2),pass.completedAt,2000L,null));
        var metrics=WorkflowEvidenceService.metrics(events,List.of(fail,pass),start,null);
        assertEquals(0.5,metrics.byStage().get("MAVEN_VALIDATION").successRate());assertEquals(1,metrics.buildRetryAttempts());
        assertEquals(3000.0,metrics.meanBuildRecoveryMs());assertNull(metrics.workflowEndToEndMs());
    }
}
