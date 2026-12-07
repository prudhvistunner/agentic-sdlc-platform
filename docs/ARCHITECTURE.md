# Architecture and data flow

Current logical architecture as demonstrated on 7 December 2026. Java 17, Spring Boot 3.5.16, Maven and file-backed H2 are used for the platform and reviewed target. The greenfield draft is a separate candidate and not the validated target.

## System architecture

![Logical architecture](diagrams/architecture.png)

| Component | Implementation / responsibility |
|---|---|
| REST and lifecycle | Workflow controller, validated domain entities, explicit state transitions, optimistic locking and transactional admission |
| AI provider | `AiProvider`, `CopilotCliProvider`: bounded subprocess, restricted tool flags, prompt/output caps, deadline and typed errors; not OS isolation |
| Requirements | `RequirementAnalysisService`: strict JSON, normalized requirements, human clarification, versioned attempts |
| Planning | `PlanningService`, `PlanJson`, `BrownfieldSourceReader`: source evidence, validated acyclic graph, criteria coverage, release synchronization |
| Governance | `PlanApprovalService`, `OperatorAccess`: local token, exact versions, SHA-256 proposal identity, explicit decision |
| Source generation | `GenerationService` (batch) or `TaskDraftService` (sequential dependency-ready patches, selected context, two attempts, atomic rejected patch) |
| Validation | `BuildValidationService`, `LocalMavenValidation`: operator-reviewed snapshot, isolated temporary Maven workspace, actual Surefire reports |
| Verification | `VerificationService`, `VerificationDag`: integrity, three parallel checks and synchronized join |
| Handoff | `PrototypeHandoffService`: separate decision on exact reviewed build and verification digest; source archive only |
| Persistence | H2/JPA: workflows, tasks, dependencies, context, ADRs, attempts, approvals, artifacts, metrics and evidence |
| Synthetic scheduler | `ParallelTaskScheduler`: separate deterministic execution lane, bounded workers, dependency admission and restart reconciliation |

## Data flow: reviewed URL shortener

![Level-1 URL shortener data flow](diagrams/data-flow.png)

Management endpoints require Basic auth; public redirects resolve cached or stored link records, check expiry/deletion and enqueue a click on success. The queue holds only code and UTC day; scheduled aggregation writes daily totals. The retention job removes old counters but keeps link tombstones. The public listener is loopback-only. No outbound fetching of arbitrary destination URLs is necessary for the redirect.

| API | Behavior |
|---|---|
| POST `/api/links` | 201 + code/shortUrl/expiry; 400 invalid URL; 401 missing or bad credentials |
| GET `/{code}` | 302 Location; 404 unknown/deleted; 410 expired; 429 rate limited |
| GET `/api/links/{code}` | Authenticated link metadata |
| GET `/api/links/{code}/analytics` | Authenticated total and daily aggregated counts |
| DELETE `/api/links/{code}` | Authenticated soft delete; 204 on success |
| GET `/actuator/health`, `/actuator/metrics` | Public health; authenticated metrics |

## Executable verification graph

![Verification graph](diagrams/workflow-dag.png)

The graph is independent of the AI-planned implementation DAG. The security branch invokes a real five-test Maven harness for the reviewed `com.example.shortener` app; the documentation branch checks README structure; the performance branch checks operator-attested transcript consistency. All three must pass before the join. A separate approval unlocks the exact reviewed source ZIP, not deployment.

## Design decisions and trade-offs

- Graph validation uses Kahn topological traversal and hashed adjacency structures: expected O(V+E) time and space. Transitive downstream traversal is O(V+E) worst case.
- Sequential source patches avoid concurrent write conflicts; parallel independent verification gives concurrency without sharing mutable source files. Drafted is not synonymous with tested or executed.
- Versioned requirement/plan identities and fingerprints prevent stale approvals. Selected brownfield source changes require a new plan and approval before execution.
- SecureRandom Base62 with bounded retries and database uniqueness protects code allocation. Cached lookup is expected O(1), indexed database lookup typically O(log n); striped locks bound lock memory. Click aggregation is expected O(b) for a batch of size b; analytics reads O(d) retained day buckets. See [source review](GENERATED_SOURCE_REVIEW.md).
- The local CLI and Maven execution boundaries reduce accidental side effects but are not security sandboxes. Execute only reviewed code and trusted build dependencies. H2, single local operator, Basic auth over loopback HTTP, non-durable click buffer and single-instance limiter are deliberate prototype trade-offs.

## Scope of recovery

Failed plan responses are preserved; two bounded retries are permitted for eligible greenfield plans. Source drift can trigger a bounded pre-execution brownfield replan. Rejected task patches preserve the prior candidate; interrupted runs safe-stop. There is no runtime deployment rollback, automatic running-task replan or production release authorization. Refer to [traceability](REQUIREMENTS_TRACEABILITY.md) and [delivery evidence](DELIVERY_EVIDENCE.md).
