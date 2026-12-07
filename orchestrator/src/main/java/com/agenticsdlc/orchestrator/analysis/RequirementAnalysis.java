package com.agenticsdlc.orchestrator.analysis;

import java.util.List;

/** Validated proposal, not human approval or verified engineering evidence. */
public record RequirementAnalysis(String normalizedRequirement,
                                  List<String> functionalRequirements,
                                  List<String> nonFunctionalRequirements,
                                  List<String> constraints,
                                  List<String> assumptions,
                                  List<String> acceptanceCriteria,
                                  List<String> risks,
                                  List<String> clarificationQuestions) {
    public RequirementAnalysis {
        functionalRequirements = List.copyOf(functionalRequirements);
        nonFunctionalRequirements = List.copyOf(nonFunctionalRequirements);
        constraints = List.copyOf(constraints);
        assumptions = List.copyOf(assumptions);
        acceptanceCriteria = List.copyOf(acceptanceCriteria);
        risks = List.copyOf(risks);
        clarificationQuestions = List.copyOf(clarificationQuestions);
    }
}
