package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.planning.PlanProposal;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class TaskDraftTests {
    private static PlanProposal.Task task(String id,TaskType type,String... deps){return new PlanProposal.Task(id,id,"draft",type,List.of(deps),List.of(),RiskLevel.LOW,false);}
    private static String patch(String path){return "{\"files\":[{\"path\":\""+path+"\",\"content\":\"new content\"}],\"notes\":\"unvalidated\"}";}
    @Test void dependencyGatesAndReleaseExclusion(){
        var tasks=List.of(task("T",TaskType.TESTING,"I"),task("I",TaskType.IMPLEMENTATION),task("D",TaskType.DOCUMENTATION,"I"),task("R",TaskType.RELEASE_READINESS,"T","D"));
        assertEquals("I",TaskDraftCodec.next(tasks,Set.of()).id());assertEquals("T",TaskDraftCodec.next(tasks,Set.of("I")).id());assertEquals("D",TaskDraftCodec.next(tasks,Set.of("I","T")).id());assertNull(TaskDraftCodec.next(tasks,Set.of("I","T","D")));
    }
    @Test void rejectsUnselectedReplacementAndCaseAlias(){
        String path="src/main/java/demo/App.java";var previous=Map.of(path,"old");
        assertThrows(IllegalArgumentException.class,()->TaskDraftCodec.parse(patch(path),TaskType.IMPLEMENTATION,previous,Set.of()));
        assertThrows(IllegalArgumentException.class,()->TaskDraftCodec.parse(patch("src/main/java/demo/app.java"),TaskType.IMPLEMENTATION,previous,Set.of(path)));
        assertEquals("new content",TaskDraftCodec.parse(patch(path),TaskType.IMPLEMENTATION,previous,Set.of(path)).files().get(0).content());assertEquals("old",previous.get(path));
    }
    @Test void enforcesTaskWriteScopeAndSafePaths(){
        assertThrows(IllegalArgumentException.class,()->TaskDraftCodec.parse(patch("pom.xml"),TaskType.TESTING,Map.of(),Set.of()));
        assertThrows(IllegalArgumentException.class,()->TaskDraftCodec.parse(patch("src/main/java/demo/App.java"),TaskType.SECURITY_VALIDATION,Map.of(),Set.of()));
        assertThrows(IllegalArgumentException.class,()->TaskDraftCodec.parse(patch("../README.md"),TaskType.IMPLEMENTATION,Map.of(),Set.of()));
        assertThrows(IllegalArgumentException.class,()->TaskDraftCodec.parse(patch("README.md"),TaskType.RELEASE_READINESS,Map.of(),Set.of()));
        assertEquals(1,TaskDraftCodec.parse(patch("src/test/java/demo/AppTest.java"),TaskType.TESTING,Map.of(),Set.of()).files().size());
    }
    @Test void strictJsonAndContextSelection(){
        assertThrows(IllegalArgumentException.class,()->TaskDraftCodec.parse("{\"files\":[],\"notes\":\"a\",\"notes\":\"b\"}",TaskType.IMPLEMENTATION,Map.of(),Set.of()));
        assertThrows(IllegalArgumentException.class,()->TaskDraftCodec.selection("{\"paths\":[\"unseen\"]}",Set.of("known")));
        assertThrows(IllegalArgumentException.class,()->TaskDraftCodec.selection("{\"paths\":[\"known\",\"known\"]}",Set.of("known")));
        assertEquals(Set.of("known"),TaskDraftCodec.selection("{\"paths\":[\"known\"]}",Set.of("known")));
    }
    @Test void noWriteInspectionIsNotTestEvidence(){
        var result=TaskDraftCodec.parse("{\"files\":[],\"notes\":\"Execution pending\"}",TaskType.TESTING,Map.of(),Set.of());
        assertTrue(result.files().isEmpty());assertEquals("Execution pending",result.notes());
    }
}
