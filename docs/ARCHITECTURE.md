# Architecture

## Current scope

The current implementation provides a Spring Boot orchestrator foundation with persisted workflow, task, dependency, context, and architecture-decision domain models. Lifecycle transitions are centralized on the workflow and task entities, and REST APIs support workflow creation and inspection. It contains a working local synthetic workflow engine; an optional AI transport adapter is available, but real workflow agents and code generation are not yet implemented.

## Separation between orchestrator and target application

The **orchestrator** owns governed SDLC planning and coordination. It should remain separate from the application being changed:

- **Orchestrator**: requirements interpretation, task decomposition, planning, policy checks, approvals, workflow state, audit lineage, retries, rollback coordination, metrics, and agent/tool coordination.
- **Target application**: source code, APIs, schemas, tests, build configuration, and deployment artifacts that belong to the repository or system being changed.

The target application is treated as an external execution boundary. Tool adapters in the orchestrator should operate through scoped, reviewed interfaces rather than direct coupling. This separation prevents platform control logic from being mixed with application domain logic and allows independent lifecycle, deployment, access policy, and observability boundaries.

The existing `url-shortener` directory is reserved for a future target application example and must remain empty until separately approved.

## Planned workflow architecture

The planned workflow will be modeled as a stateful pipeline with explicit stages and controlled transitions:

1. **Requirement understanding** — normalize and record the requested outcome.
2. **Ambiguity resolution** — identify unknowns and produce questions or assumptions.
3. **Task decomposition** — derive bounded work units and dependencies.
4. **Codebase reasoning** — inspect brownfield structure, constraints, and impacts.
5. **Planning** — create sequential and parallel execution plans.
6. **Execution** — invoke agents and tools within governance boundaries.
7. **Verification** — run generated checks and evaluate entry/exit gates.
8. **Decision and approval** — record decisions and require human approval where policy demands it.
9. **Release preparation** — prepare documentation, release evidence, and controlled change records.

Planned architectural components:

- `workflow`: workflow definitions, state machines, and transition orchestration.
- `agent`: agent contracts and specialized implementations.
- `governance`: policies, approvals, authorization, and change control.
- `tools`: bounded adapters for repository, build, test, and deployment operations.
- `observability`: tracing, metrics, and audit integration.
- `repository`: persisted workflow and decision state.
- `model`: domain entities and immutable decision data.
- `service`: use-case orchestration independent of transport concerns.
- `controller`: external API boundary.
- `exception`: typed errors and safe response translation.

## Execution principles

The proposed architecture separates sequential stages from independently schedulable parallel work, synchronizes joined work before downstream gates, and persists workflow state for recovery. Decision lineage will connect inputs, assumptions, plans, actions, test evidence, approvals, and outcomes.

Failure handling is planned to include bounded retries, explicit fallback paths, rollback coordination, and safe-stop behavior. Dynamic replanning may revise remaining work without silently changing completed decisions or bypassing governance gates.

## Phase 2 persistent domain state

Phase 2 introduces JPA persistence for workflow runs, tasks, task dependencies, versioned workflow context, and architecture decisions. UUID identifiers and optimistic locking are used for workflow and task state. Timestamps are stored as `Instant` values in UTC semantics. Unidirectional entity relationships and database indexes/constraints keep the persistence model bounded and avoid exposing JPA entities through REST.

The workflow and task lifecycle services define explicit allowed transitions and reject terminal or illegal transitions. Task status and timestamps are mutated only through lifecycle operations: retryable tasks clear stale completion timestamps on resume, and the first execution start timestamp is preserved. WorkflowTask retry configuration counts additional attempts after the initial attempt.

The workflow service is transactional and supports creation and inspection without scheduling or executing work. REST responses use DTOs rather than JPA entities, and workflow pagination is ordered deterministically.

Task dependencies are persisted with duplicate and self-dependency constraints. Transactional domain validation rejects nonexistent tasks, duplicate dependencies, self-references, cross-workflow dependencies, and incompatible plan versions. Context and decision source tasks must belong to the workflow and compatible plan. Superseded decisions must exist in the same workflow. Historical decision records are not updated through the current implementation.

Dependency graph and execution planning use bounded in-memory structures over persisted tasks and dependencies. Construction uses `HashMap` task lookup, `HashSet` edge deduplication, adjacency lists and in-degree counters. Kahn traversal validates cycles and produces topological order in expected O(V + E) time and O(V + E) space. Immediate and transitive downstream traversal use immutable adjacency snapshots and iterative queue traversal; transitive traversal is O(V + E) and deduplicates affected tasks with `HashSet`. Persisted dependency state is not yet a general DAG scheduler with distributed recovery.

## Stateful parallel execution

The scheduler reserves at most four worker slots globally, backed by a four-thread executor with a bounded four-entry queue. One coordinator monitor serializes short scheduling and completion decisions. An event-driven round-robin queue of active workflows shares free slots; no worker waits for dependent tasks or holds a database transaction during execution.

Each execution owns one immutable dependency graph, task snapshots, prerequisite counts, committed output maps and ready IDs. Graph coordination is expected O(V + E) per successful plan, excluding database access, output sizes and cross-workflow queue coordination. Database claims independently check prerequisites, active plan, attempt budget and risk policy. On successful commit, the coordinator updates only direct children. Finalization validates the persisted plan once after all tasks have succeeded, rather than scanning after every result.

Workflow locks precede task locks in claims and result recording. Immutable request/result identities include workflow, plan, task and attempt. Output maps are stored as JSON; older synthetic key=value records are read for compatibility. Managed entities are not passed to worker executors. Graph readiness can be reconstructed from committed success records, but interrupted workflows are never automatically replayed.

Synthetic mode permits only low-risk tasks that do not require approval. Entry gates verify eligibility and exit gates check outcome, identity, timestamps, output and an evidence reference. Synthetic evidence references are markers, not proof of real artifacts. Real human approvals, tool restrictions and actual artifact verification are later milestones.

A failed task atomically fails the workflow, blocks unstarted tasks and invalidates other running tasks. Cancellation stops the active plan similarly, preserves committed results, and rejects late results. Already-dispatched work may finish; completion waits for worker callbacks to drain. No external compensation is claimed. A startup runner invokes transactional safe-stop for interrupted RUNNING or VALIDATING workflows. Database unavailability during reconciliation is logged and requires operator intervention/restart. The coordinator is single-instance only and does not provide durable distributed scheduling or exactly-once external effects.

## Persistence and observability

Initial persistence uses file-based H2 for the orchestrator. Tests use isolated in-memory H2. Actuator currently exposes only health and info. The prototype is local and unauthenticated and is not production hardened. H2 files are not encrypted as an application feature, credentials and sensitive values must not be stored in workflow fields, and no distributed audit, backup, or secret-management implementation exists. Production storage, detailed audit persistence, distributed tracing, and operational metrics remain future work and have not been verified by runtime evidence here.

## Phase 4.1: AI transport boundary

`AiProvider` accepts immutable `AiRequest` values and returns immutable `AiResponse` values. `CopilotCliProvider` uses an argument-list `ProcessBuilder` invocation, separate per-request temporary directories, a nonblocking semaphore (default two concurrent calls), a shared per-call deadline (default 120 seconds), two concurrent stream readers, UTF-8 input limits and independent bounded stdout/stderr captures (default 256 KiB each). It closes stdin, reports typed sanitized errors, and attempts process-tree termination and workspace cleanup on every outcome. No JPA transaction is required. A busy provider rejects excess calls rather than creating an unbounded queue; future orchestration policy will decide whether to retry. Error classification uses conservative diagnostic heuristics.

The CLI is configured with a restricted tool allowlist containing only `ask_user`, which is also disabled, explicit deny rules, disabled built-in MCP servers and computer-use, and no custom instructions. No unrestricted shell invocation or raw prompt endpoint is introduced. Additional MCP server names can be disabled through operator configuration. A clean, trusted local CLI profile without custom plugins, hooks or MCP servers is required for controlled operation; CLI tool restrictions do not constitute an OS sandbox. CLI settings, model/service behavior, version compatibility, local process arguments, and best-effort descendant termination are explicit limitations. Do not submit confidential prompts or run this as a public service.

`AiConfiguration` exposes an optional fixed-prompt startup smoke test only when explicitly enabled. It validates `AGENT_READY`. By default the provider is disabled and the existing synthetic scheduler remains unchanged. This transport is not structured AI planning, a human approval implementation, or actual source generation.

## Phase 4.2: Requirement understanding and clarification

A dedicated analysis REST controller invokes `RequirementAnalysisService`. A short transaction locks the workflow, verifies eligibility and prompt budget, creates an attempt with a unique correlation ID and requirement version, and commits ANALYZING. The provider call runs outside a database transaction. A strict, bounded Jackson parser accepts only the exact JSON schema, with no duplicate/unknown fields, non-string items, Markdown fences or trailing tokens. It rejects missing required lists and invalid sizes. Schema validation does not establish semantic accuracy.

A second short transaction verifies attempt identity, workflow status and active requirement version, then stores the validated result and provider timing. The original requirement remains unchanged. A question-free result updates the normalized requirement and transitions to PLANNING; open questions transition to AWAITING_CLARIFICATION. Ordered human answers are persisted in the next version, and accumulated question/answer pairs are included in the next prompt. At most three analysis rounds are allowed; unresolved ambiguity causes SAFE_STOPPED. Provider or validation failure records a sanitized category and fails the workflow. Startup reconciliation marks interrupted analysis attempts INTERRUPTED and stops the workflow without replay.

The new analysis table preserves versioned results and human answers; it is not a comprehensive audit system. Synthetic plan registration rejects workflows with analysis history to avoid bypassing future governance. Existing synthetic demos on separate workflows remain supported. Human approval, codebase inspection, code generation, retries, dynamic replanning and release gates are still pending. Phase 5A adds architecture and task proposals. Synchronous REST analysis has no separate cancellation endpoint; the CLI deadline bounds a request.


## Phase 5A: AI architecture and dependency-linked task proposal

The planning service claims a workflow in PLANNING with a successful, question-free analysis at the current requirement version. It stores a unique planning attempt per workflow, requirement version and plan version, then calls the configured AI provider outside the transaction. The prompt includes normalized requirements, constraints, risks and numbered acceptance criteria. A strict, size-bounded JSON validator accepts a design summary, components, APIs, data flows, proposed architecture decisions, risks and 5–24 task proposals. Java assigns risk and approval metadata rather than trusting the model. The dependency graph rejects cycles, unknown/duplicate references and disconnected release paths. Topological propagation checks implementation-to-test/security relationships and the unique release join. Graph processing is expected O(V+E) for fixed stage types; parsing and acceptance references add their own bounded costs. Every acceptance criterion must be referenced by a testing task; this verifies mapping, not semantic completeness.

A short commit transaction validates the active attempt and versions, stores the proposal, source-analysis correlation, decision records marked PROPOSED, provider latency and workflow context, then moves the workflow to AWAITING_APPROVAL. No executable tasks are registered and no code is generated. Existing synthetic execution remains disallowed for analyzed workflows. Interrupted planning is safely stopped at startup; no automatic replay or retry. The plan is proposed, not human-approved. Phase 5B extends this path to explicit BROWNFIELD workflows with a selected-source snapshot. The clarified AMBIGUOUS scenario supported here is new development.

## Phase 5B: Bounded brownfield source evidence

A trusted local operator supplies an absolute source root and an explicit comma-separated selection of up to eight Java files under `src/main/java/` or `pom.xml`, including at least one Java file. The reader does not recursively scan the repository. It rejects traversal, symlinks, invalid UTF-8 and oversized content rather than silently truncating. At most 16,000 source bytes are read; the complete prompt must also fit the provider budget (default 8,000 bytes). The local read is bounded and occurs in the planning claim transaction; configure a local static directory, not a remote or concurrently modified tree. Path checks are not an OS sandbox and do not protect against all filesystem races or hard links.

The exact source snapshot is stored with the immutable planning attempt, including relative path, content and SHA-256 of original bytes. The provider receives the source as untrusted data, then returns sourceFindings with selected paths and contiguous evidence quotations. The parser checks that every selected file is referenced and each evidence excerpt exists in its captured content; this does not prove the semantic interpretation or repository-wide completeness. The REST response exposes file identities and quoted findings, not the full source snapshot. The snapshot is sensitive data if selected code contains secrets; use only reviewed, authorized source. No code is modified and no task is registered or executed. Missing configuration fails closed. Brownfield workflow execution and source-drift checking at approval/execution remain future work.

## Phase 6: human approval boundary

`ApprovalController` checks a local operator token; `PlanApprovalService` locks the workflow row and finds the successful proposal for the active version pair. The fingerprint covers the attempt/workflow/source analysis IDs, versions, exact persisted proposal and selected source snapshot with length-prefixed UTF-8 fields. One immutable decision per attempt is enforced by its primary key. The approval records the shared local operator principal, rationale and timestamp. Rejection is terminal; approving records authorization for the plan but does not register tasks or start the scheduler. `requireApproved` is a transaction-mandatory admission check for the future executor. It rechecks the plan fingerprint and brownfield source identities. Phase 7A calls this admission hook before batch artifact generation. Per-task runtime authorization and separate release approval are not yet implemented; the synthetic scheduler remains separate. All tasks, including tests and docs, require plan approval regardless of their proposed risk. A changed selected source blocks approval/admission; it is not automatic replanning or a complete repository integrity check.

Security boundary: the token authenticates a single local operator role, not distinct human identities. No token is persisted; the named token environment variable is removed from the Copilot subprocess. The existing CLI restrictions are not an operating-system sandbox. Do not expose the prototype over a network. Future execution must enforce file write policies and independent release authorization.

## Phase 7A: approved batch source generation

`GenerationState.claim` locks the workflow and invokes the mandatory plan admission check. The immutable plan and requirement versions and source-analysis ID determine the generation prompt. One generation attempt per planning attempt is database constrained. `GenerationService` invokes the restricted provider outside a database transaction; then `ArtifactCodec` validates a strict bounded JSON response, allowlists conventional text-only Java/Maven paths, rejects duplicate/case-colliding names, Windows device names and traversal, and requires a POM, README, production Java and test Java. The result is stored as text, not written into the orchestrator workspace. SHA-256 manifests and a ZIP are generated from stored content. Admission, persistence and lifecycle updates are transactional; archive access requires the local operator token. No generated file is executed automatically. Format validation is not semantic security review and does not guarantee valid source, dependencies, compilation or test coverage.

The stage batches the approved plan into one coherent generation request rather than executing individual DAG tasks; it does not register synthetic tasks or claim task success. It transitions RUNNING to VALIDATING on valid artifact output. Failure is terminal, and interrupted attempts are safe-stopped on restart; GENERATED artifacts awaiting validation are preserved. The existing synthetic cancellation endpoint rejects analyzed workflows. The response limit is 220,000 UTF-8 bytes and 48 files, with up to 50,000 characters per file. The provider's configured limits still apply. Brownfield editing is blocked until a complete baseline can be captured and safely modified. Build verification, per-task scheduling, independent release approval, bounded retry/replanning, and full evidence collection remain future work.

### Phase 7B: reviewed source build validation

The original AI output remains immutable in `generation_attempts`. A human-reviewed revision of the 36-file generated project is supplied in `url-shortener/`. The source review endpoint snapshots exactly the original generated path set, compares per-file SHA-256 values, and binds a separately approved execution to the reviewed source fingerprint and generation ID. The runner copies those bytes into a fresh temporary project, launches the installed Maven 3.9.x Java launcher with fixed `clean verify` goals and a reduced environment, and checks Surefire XML counts. The result and snapshot are persisted in `build_validation_attempts`. A global single-build admission gate, 30–900 second timeout, maximum three attempts per generation, output cap, and restart interruption handling bound execution. Build success requires exit code zero, nonzero executed tests, and no failures, errors or skips. It does not imply release authorization or performance/security verification.

This is an explicitly authorized local execution feature, **not an OS sandbox**. Maven and generated tests execute arbitrary JVM code under the local user's permissions. Review all files including the POM before enabling; use an isolated disposable environment without secrets for untrusted inputs. Maven settings and child environment are restricted but do not prevent arbitrary filesystem/network access. A fixture can exercise the pipeline but is not a Maven build. Original generation `buildVerified` remains false: reviewed-build evidence is a separate record. No real DAG task-level execution, release approval, automated repair, or full brownfield modification is claimed by this milestone.
