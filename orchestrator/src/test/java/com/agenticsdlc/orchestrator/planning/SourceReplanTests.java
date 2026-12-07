package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.ai.*;
import com.agenticsdlc.orchestrator.analysis.RequirementAnalysisService;
import com.agenticsdlc.orchestrator.dto.CreateWorkflowRequest;
import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;
import com.agenticsdlc.orchestrator.governance.*;
import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.service.WorkflowService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterAll;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties={"agentic.ai.enabled=true","agentic.ai.smoke-test=false","agentic.ai.max-prompt-bytes=12000",
    "spring.datasource.url=jdbc:h2:mem:source-replan-test;DB_CLOSE_DELAY=-1","spring.jpa.hibernate.ddl-auto=create-drop"})
@ActiveProfiles("test")
@Import(SourceReplanTests.Fixture.class)
class SourceReplanTests {
    private static final String SOURCE="src/main/java/demo/LinkService.java";
    private static final Path ROOT=createRoot();
    private static Path createRoot(){try{var root=Files.createTempDirectory("replan-test");Files.createDirectories(root.resolve(SOURCE).getParent());return root;}catch(Exception ex){throw new IllegalStateException(ex);}}
    @AfterAll static void cleanSource() throws Exception {
        try (var paths=Files.walk(ROOT)) { for(var path:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path); }
    }
    @DynamicPropertySource static void props(DynamicPropertyRegistry registry){registry.add("agentic.brownfield.root",ROOT::toString);registry.add("agentic.brownfield.files",()->SOURCE);}
    @Autowired WorkflowService workflows;
    @Autowired RequirementAnalysisService analysis;
    @Autowired PlanningService planning;
    @Autowired SourceReplanService revisions;
    @Autowired PlanApprovalService approvals;
    @Autowired PlanApprovalRepository approvalRecords;
    @Autowired TransactionTemplate transaction;
    @TestConfiguration(proxyBeanMethods=false)
    static class Fixture {
        @Bean @Primary AiProvider sourceReplanProvider(){return request->{
            String response="""
                {"normalizedRequirement":"Preserve link contracts and add expiry","functionalRequirements":["Add expiry"],
                "nonFunctionalRequirements":[],"constraints":[],"assumptions":[],"acceptanceCriteria":["Existing links remain valid"],"risks":[],"clarificationQuestions":[]}
                """;
            if(request.prompt().contains("Produce a concrete architecture")){
                boolean replan=request.prompt().contains("This supersedes an earlier, unexecuted plan");
                String evidence=replan?"int version = 2":"int version = 1";
                assertTrue(request.prompt().contains(evidence));
                String valid=PlanJsonTests.VALID.strip();
                response=valid.substring(0,valid.length()-1)+",\"sourceFindings\":[{\"path\":\""+SOURCE+"\",\"evidence\":\""+evidence+"\",\"finding\":\"Observed storage version\"}]}";
            }
            return new AiResponse(request.correlationId(),"test-fixture",response,Duration.ofMillis(1),0);
        };}
    }
    @Test void observedSourceChangeSupersedesApprovedPlanAndRequiresFreshDecision() throws Exception {
        Files.writeString(ROOT.resolve(SOURCE),"class LinkService { int version = 1; }\n");
        UUID id=workflows.create(new CreateWorkflowRequest("Source change","Add expiry",ScenarioType.BROWNFIELD)).id();
        analysis.analyze(id,null); planning.generate(id);
        var old=approvals.review(id);
        var oldApproval=approval(old);
        approvals.decide(id,oldApproval);
        var req=new SourceReplanService.Request(old.planningAttemptId(),old.requirementVersion(),old.planVersion(),"Upstream source changed");
        assertThrows(InvalidStateTransitionException.class,()->revisions.revise(id,req));
        Files.writeString(ROOT.resolve(SOURCE),"class LinkService { int version = 2; }\n");
        assertThrows(InvalidStateTransitionException.class,()->transaction.execute(s->approvals.requireApproved(id)));
        var change=revisions.revise(id,req);
        assertEquals(2,change.newPlanVersion());assertEquals(List.of(SOURCE),change.changedPaths());
        assertEquals(1,revisions.history(id).size());assertTrue(approvalRecords.existsById(old.planningAttemptId()));
        assertThrows(InvalidStateTransitionException.class,()->revisions.revise(id,req));
        var next=planning.generate(id);
        assertEquals(2,next.attempts().size());assertEquals(2,next.planVersion());
        assertEquals("int version = 2",next.attempts().get(1).proposal().sourceFindings().get(0).evidence());
        var fresh=approvals.review(id);assertEquals("PENDING",fresh.approvalStatus());assertNotEquals(old.fingerprint(),fresh.fingerprint());
        assertThrows(InvalidStateTransitionException.class,()->approvals.decide(id,oldApproval));
        assertThrows(InvalidStateTransitionException.class,()->transaction.execute(s->approvals.requireApproved(id)));
        approvals.decide(id,approval(fresh));
        assertEquals(fresh.planningAttemptId(),transaction.execute(s->approvals.requireApproved(id)).getId());
    }
    @Test void comparesAddedRemovedAndModifiedPathsWithoutOrderingNoise(){
        var a=List.of(file("a","1"),file("b","2"),file("c","3"));
        assertTrue(SourceReplanService.changedPaths(a,List.of(a.get(2),a.get(0),a.get(1))).isEmpty());
        assertEquals(List.of("a","b","d"),SourceReplanService.changedPaths(a,List.of(file("b","new"),file("c","3"),file("d","4"))));
    }
    private static SourceSnapshot.FileIdentity file(String path,String hash){return new SourceSnapshot.FileIdentity(path,hash);}
    private static ApprovalRequest approval(ApprovalReview r){return new ApprovalRequest(r.planningAttemptId(),r.requirementVersion(),r.planVersion(),r.fingerprint(),PlanApproval.Decision.APPROVE,"Reviewed source and plan");}
}
