package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.model.TaskType;
import com.agenticsdlc.orchestrator.model.RiskLevel;
import java.util.List;

public record PlanProposal(String architecture, List<String> components, List<String> apis,
        List<String> dataFlows, List<Decision> decisions, List<String> risks, List<Task> tasks, List<SourceFinding> sourceFindings) {
    public PlanProposal { sourceFindings = sourceFindings == null ? List.of() : List.copyOf(sourceFindings); }
    public record SourceFinding(String path, String evidence, String finding) { }
    public record Decision(String title, String choice, String rationale, List<String> alternatives) { }
    public record Task(String id, String name, String description, TaskType type,
            List<String> dependsOn, List<Integer> acceptanceCriteria, RiskLevel risk,
            boolean approvalRequired) { }
}
