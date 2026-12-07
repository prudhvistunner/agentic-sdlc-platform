package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.ai.*;
import com.agenticsdlc.orchestrator.model.*;
import com.agenticsdlc.orchestrator.workflow.graph.*;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Component
public class PlanJson {
    private final ObjectMapper mapper = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(10).maxStringLength(4000).maxNumberLength(10).build()).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public PlanProposal parse(String raw, UUID correlation, int criterionCount) {
        return parse(raw, correlation, criterionCount, null);
    }

    public PlanProposal parse(String raw, UUID correlation, int criterionCount, SourceSnapshot snapshot) {
        String stage = "RESPONSE_BOUNDS";
        try {
            require(raw != null && raw.length() <= 65536 && criterionCount > 0 && criterionCount <= 20);
            stage = "JSON_SYNTAX_OR_TRAILING_CONTENT";
            JsonNode root = mapper.readTree(raw);
            stage = "ROOT_SCHEMA";
            if (snapshot == null) fields(root, "architecture", "components", "apis", "dataFlows", "decisions", "risks", "tasks");
            else fields(root, "architecture", "components", "apis", "dataFlows", "decisions", "risks", "tasks", "sourceFindings");
            stage = "SOURCE_FINDINGS";
            List<PlanProposal.SourceFinding> findings = new ArrayList<>();
            if (snapshot != null) {
                Map<String, String> source = new HashMap<>();
                snapshot.files().forEach(f -> source.put(f.path(), f.content()));
                Set<String> covered = new HashSet<>();
                for (JsonNode node : array(root.get("sourceFindings"), 1, 24)) {
                    fields(node, "path", "evidence", "finding");
                    String path = str(node.get("path"), 240);
                    String evidence = str(node.get("evidence"), 400);
                    require(source.containsKey(path) && source.get(path).contains(evidence));
                    covered.add(path);
                    findings.add(new PlanProposal.SourceFinding(path, evidence, str(node.get("finding"), 600)));
                }
                require(covered.equals(source.keySet()));
            }
            stage = "DECISION_SCHEMA_OR_BOUNDS";
            var decisions = new ArrayList<PlanProposal.Decision>();
            Set<String> titles = new HashSet<>();
            for (JsonNode node : array(root.get("decisions"), 1, 10)) {
                fields(node, "title", "choice", "rationale", "alternatives");
                String title = str(node.get("title"), 150);
                require(titles.add(title));
                decisions.add(new PlanProposal.Decision(title, str(node.get("choice"), 600),
                        str(node.get("rationale"), 600), strings(node.get("alternatives"), 1, 5, 300)));
            }
            stage = "TASK_SCHEMA_OR_COUNT";
            var tasks = new ArrayList<PlanProposal.Task>();
            for (JsonNode node : array(root.get("tasks"), 5, 24)) {
                stage = "TASK_SCHEMA_OR_FIELDS";
                fields(node, "id", "name", "description", "type", "dependsOn", "acceptanceCriteria");
                String id = str(node.get("id"), 32);
                require(id.matches("[A-Za-z][A-Za-z0-9_-]{0,31}"));
                stage = "TASK_TYPE";
                TaskType type = TaskType.valueOf(str(node.get("type"), 32));
                require(Set.of(TaskType.IMPLEMENTATION, TaskType.TESTING, TaskType.SECURITY_VALIDATION,
                        TaskType.DOCUMENTATION, TaskType.RELEASE_READINESS).contains(type));
                stage = "TASK_CRITERIA_INDICES";
                var criteria = new LinkedHashSet<Integer>();
                for (JsonNode criterion : array(node.get("acceptanceCriteria"), 0, criterionCount)) {
                    require(criterion.isIntegralNumber() && criterion.canConvertToInt());
                    int index = criterion.intValue();
                    require(index >= 1 && index <= criterionCount && criteria.add(index));
                }
                stage = "TASK_TEXT_OR_DEPENDENCY_LIST";
                // Classification is server-owned, not an AI-controlled permission.
                boolean approval = type == TaskType.IMPLEMENTATION || type == TaskType.RELEASE_READINESS;
                tasks.add(new PlanProposal.Task(id, str(node.get("name"), 150), str(node.get("description"), 800),
                        type, strings(node.get("dependsOn"), 0, 23, 32), List.copyOf(criteria),
                        approval ? RiskLevel.HIGH : RiskLevel.LOW, approval));
            }
            stage = "DEPENDENCY_GRAPH";
            validateGraph(tasks, correlation, criterionCount);
            stage = "ARCHITECTURE_TEXT_OR_LISTS";
            return new PlanProposal(str(root.get("architecture"), 2000), strings(root.get("components"), 1, 15, 400),
                    strings(root.get("apis"), 1, 15, 400), strings(root.get("dataFlows"), 1, 15, 400),
                    List.copyOf(decisions), strings(root.get("risks"), 1, 15, 400), List.copyOf(tasks), List.copyOf(findings));
        } catch (Exception invalid) {
            throw new AiExecutionException(AiFailureCategory.INVALID_RESPONSE, correlation, null,
                    invalid instanceof RuleViolation r ? r.code : stage);
        }
    }

    private static void validateGraph(List<PlanProposal.Task> tasks, UUID correlation, int count) {
        Map<String, UUID> ids = new HashMap<>();
        Map<UUID, PlanProposal.Task> byId = new HashMap<>();
        List<GraphTask> nodes = new ArrayList<>();
        List<GraphDependency> edges = new ArrayList<>();
        EnumSet<TaskType> types = EnumSet.noneOf(TaskType.class);
        Set<Integer> tested = new HashSet<>();
        UUID release = null;
        for (var task : tasks) {
            UUID id = UUID.nameUUIDFromBytes((correlation + ":" + task.id()).getBytes(StandardCharsets.UTF_8));
            rule(ids.putIfAbsent(task.id(), id) == null, "DUPLICATE_TASK_ID");
            byId.put(id, task);
            nodes.add(new GraphTask(correlation, id, 1, task.type(), task.risk(), task.approvalRequired(), 0));
            types.add(task.type());
            if (task.type() == TaskType.TESTING) tested.addAll(task.acceptanceCriteria());
            if (task.type() == TaskType.RELEASE_READINESS) { rule(release == null, "MULTIPLE_RELEASE_TASKS"); release = id; }
        }
        rule(types.size() == 5 && release != null, "MISSING_REQUIRED_TASK_TYPE");
        rule(tested.size() == count, "INCOMPLETE_TEST_CRITERIA_COVERAGE");
        for (var task : tasks) for (String dep : task.dependsOn()) {
            rule(ids.containsKey(dep), "UNKNOWN_DEPENDENCY");
            edges.add(new GraphDependency(correlation, ids.get(task.id()), ids.get(dep), 1));
        }
        var graph = DependencyGraph.of(nodes, edges, correlation, 1);
        List<UUID> order = graph.topologicalOrder();
        Map<UUID, EnumSet<TaskType>> reachable = new HashMap<>();
        Set<UUID> followsImplementation = new HashSet<>();
        for (UUID id : order) {
            var type = byId.get(id).type();
            if (type == TaskType.TESTING || type == TaskType.SECURITY_VALIDATION)
                rule(followsImplementation.contains(id), "TEST_OR_SECURITY_WITHOUT_IMPLEMENTATION_ANCESTOR");
            if (type == TaskType.IMPLEMENTATION || followsImplementation.contains(id))
                followsImplementation.addAll(graph.downstreamOf(id));
        }
        for (int i = order.size() - 1; i >= 0; i--) {
            UUID id = order.get(i);
            var descendants = EnumSet.noneOf(TaskType.class);
            for (UUID child : graph.downstreamOf(id)) {
                descendants.add(byId.get(child).type());
                descendants.addAll(reachable.get(child));
            }
            reachable.put(id, descendants);
            if (!id.equals(release)) rule(descendants.contains(TaskType.RELEASE_READINESS), "TASK_NOT_CONNECTED_TO_RELEASE");
            if (byId.get(id).type() == TaskType.IMPLEMENTATION)
                rule(descendants.contains(TaskType.TESTING) && descendants.contains(TaskType.SECURITY_VALIDATION),
                        "IMPLEMENTATION_MISSING_TEST_OR_SECURITY_DESCENDANT");
        }
    }

    public String write(Object object) {
        try { return mapper.writeValueAsString(object); }
        catch (Exception e) { throw new IllegalStateException("Cannot serialize planning data", e); }
    }
    public SourceSnapshot readSnapshot(String raw) {
        try { return new ObjectMapper().readValue(raw, SourceSnapshot.class); }
        catch (Exception e) { throw new IllegalStateException("Cannot read persisted source snapshot", e); }
    }
    public PlanProposal readStored(String json) {
        try { return mapper.readValue(json, PlanProposal.class); }
        catch (Exception e) { throw new IllegalStateException("Cannot read persisted plan proposal", e); }
    }
    private static void fields(JsonNode n, String... names) {
        require(n != null && n.isObject() && n.size() == names.length);
        for (String field : names) require(n.has(field));
    }
    private static String str(JsonNode n, int max) {
        require(n != null && n.isTextual());
        String value = n.textValue().strip();
        require(!value.isBlank() && value.length() <= max && value.indexOf('\0') < 0);
        return value;
    }
    private static JsonNode array(JsonNode n, int min, int max) {
        require(n != null && n.isArray() && n.size() >= min && n.size() <= max);
        return n;
    }
    private static List<String> strings(JsonNode n, int min, int max, int length) {
        var values = new LinkedHashSet<String>();
        for (JsonNode item : array(n, min, max)) require(values.add(str(item, length)));
        return List.copyOf(values);
    }
    private static final class RuleViolation extends IllegalArgumentException {
        private final String code;
        RuleViolation(String code) { super(code); this.code = code; }
    }
    private static void rule(boolean condition, String code) { if (!condition) throw new RuleViolation(code); }
    private static void require(boolean condition) { if (!condition) throw new IllegalArgumentException("Invalid plan proposal"); }
}
