package com.agenticsdlc.orchestrator.generation;

import java.time.Instant;
import java.util.*;

/** Fixed, executable verification graph. It is intentionally not the AI's implementation DAG. */
final class VerificationDag {
    enum Step { ARTIFACT_INTEGRITY, SECURITY_PROBE, DOCUMENTATION_CHECK, PERFORMANCE_EVIDENCE_CHECK, VERIFICATION_JOIN }
    record Node(Step step,List<Step> dependsOn,String status,Instant startedAt,Instant completedAt,String evidence) {
        Node { dependsOn=List.copyOf(dependsOn); }
        Node running(){return new Node(step,dependsOn,"RUNNING",Instant.now(),null,null);}
        Node finished(boolean passed,String evidence){return new Node(step,dependsOn,passed?"PASSED":"FAILED",startedAt,Instant.now(),evidence);}
        Node stopped(String reason){return new Node(step,dependsOn,status.equals("RUNNING")?"INTERRUPTED":"BLOCKED",startedAt,Instant.now(),reason);}
    }
    static List<Node> initial(){return List.of(
        node(Step.ARTIFACT_INTEGRITY),node(Step.SECURITY_PROBE,Step.ARTIFACT_INTEGRITY),
        node(Step.DOCUMENTATION_CHECK,Step.ARTIFACT_INTEGRITY),node(Step.PERFORMANCE_EVIDENCE_CHECK,Step.ARTIFACT_INTEGRITY),
        node(Step.VERIFICATION_JOIN,Step.SECURITY_PROBE,Step.DOCUMENTATION_CHECK,Step.PERFORMANCE_EVIDENCE_CHECK));}
    private static Node node(Step step,Step... deps){return new Node(step,List.of(deps),"PENDING",null,null,null);}
    static List<Step> ready(List<Node> nodes){
        Set<Step> passed=EnumSet.noneOf(Step.class);nodes.stream().filter(n->n.status().equals("PASSED")).forEach(n->passed.add(n.step()));
        return nodes.stream().filter(n->n.status().equals("PENDING")&&passed.containsAll(n.dependsOn())).map(Node::step).toList();
    }
    static List<Node> replace(List<Node> nodes,Node replacement){return nodes.stream().map(n->n.step()==replacement.step()?replacement:n).toList();}
    static Node get(List<Node> nodes,Step step){return nodes.stream().filter(n->n.step()==step).findFirst().orElseThrow();}
    static List<Node> stop(List<Node> nodes,String reason){return nodes.stream().map(n->n.status().equals("RUNNING")||n.status().equals("PENDING")?n.stopped(reason):n).toList();}
}
