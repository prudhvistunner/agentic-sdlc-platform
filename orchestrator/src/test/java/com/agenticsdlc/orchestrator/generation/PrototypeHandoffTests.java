package com.agenticsdlc.orchestrator.generation;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.agenticsdlc.orchestrator.generation.VerificationDag.*;

class PrototypeHandoffTests {
    private List<Node> passed() {
        var initial=VerificationDag.initial();var result=new ArrayList<Node>();
        Instant t=Instant.parse("2026-01-01T00:00:00Z");
        for(var n:initial){result.add(new Node(n.step(),n.dependsOn(),"PASSED",t,t.plusSeconds(1),"actual evidence fixture"));t=t.plusSeconds(2);}
        return result;
    }
    @Test void acceptsCompleteOrderedEvidence(){assertTrue(PrototypeHandoffService.allPassed(passed()));}
    @Test void rejectsMissingDuplicateAndFailedNodes(){
        var nodes=passed();nodes.remove(0);assertFalse(PrototypeHandoffService.allPassed(nodes));
        nodes.add(nodes.get(0));assertFalse(PrototypeHandoffService.allPassed(nodes));
        var complete=passed();var n=complete.get(1);complete.set(1,new Node(n.step(),n.dependsOn(),"FAILED",n.startedAt(),n.completedAt(),"failed"));assertFalse(PrototypeHandoffService.allPassed(complete));
    }
    @Test void rejectsJoinBeforeDependenciesOrAlteredEdges(){
        var nodes=passed();var join=nodes.get(4);nodes.set(4,new Node(join.step(),join.dependsOn(),"PASSED",nodes.get(0).startedAt(),join.completedAt(),"bad ordering"));assertFalse(PrototypeHandoffService.allPassed(nodes));
        nodes.set(4,new Node(join.step(),List.of(),"PASSED",join.startedAt(),join.completedAt(),"missing edges"));assertFalse(PrototypeHandoffService.allPassed(nodes));
    }
    @Test void reviewDigestBindsExactEvidenceAndBoundaries(){
        assertEquals(PrototypeHandoffService.digest("a","b"),PrototypeHandoffService.digest("a","b"));
        assertNotEquals(PrototypeHandoffService.digest("ab","c"),PrototypeHandoffService.digest("a","bc"));
        assertNotEquals(PrototypeHandoffService.digest("plan1","build1"),PrototypeHandoffService.digest("plan2","build1"));
    }
}
