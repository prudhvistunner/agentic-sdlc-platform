# Architecture

## Current scope

The current implementation provides a Spring Boot orchestrator foundation with persisted workflow, task, dependency, context, and architecture-decision domain models. Lifecycle transitions are centralized on the workflow and task entities, and REST APIs support workflow creation and inspection. It does not yet contain agents, task execution, or a workflow engine.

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

The local scheduler uses a bounded four-thread executor and a bounded 100-task work queue. It builds one `DependencyGraph` snapshot per active workflow and maintains an in-memory ready queue, prerequisite counters, upstream outputs and submitted-task state. Ready-state coordination is synchronized per workflow; bulk-loaded task/dependency state avoids repeated full graph scans and per-edge `findById` calls.

Graph readiness processing is expected O(V + E) excluding database and task-execution costs. Successful task completion decrements only downstream prerequisite counters and persists newly ready task IDs in a bulk operation. Failure propagation traverses downstream successors iteratively. The scheduler does not hold transactions or managed JPA entities during worker execution.

Database lock ordering is workflow first, then task. This is consistent across plan registration, workflow start, task claim, result recording and failure propagation. Optimistic locking remains enabled for stale update detection.

Independent branches execute concurrently; dependent tasks remain blocked until every mandatory prerequisite commits successfully. Queue rejection returns ready work to the coordinator rather than failing the workflow; workers completing later trigger rescheduling. External exactly-once execution is not claimed: persistence and synthetic execution may be retried only through the bounded local state machine.

Entry gates fail closed for approval-required and high-risk tasks. The local synthetic executor is limited to low-risk synthetic tasks and performs no source mutation, shell execution, or external network access. Exit gates reject stale plan results, failed outcomes, and missing output context.

Interrupted `RUNNING` tasks are reconciled to invalidated/safe-stopped states on restart. They are not automatically replayed because interruption can occur after non-idempotent side effects. Durable distributed coordination and replay guarantees remain future work.

## Persistence and observability

Initial persistence uses file-based H2 for the orchestrator. Tests use isolated in-memory H2. Actuator currently exposes only health and info. The prototype is local and unauthenticated and is not production hardened. H2 files are not encrypted as an application feature, credentials and sensitive values must not be stored in workflow fields, and no distributed audit, backup, or secret-management implementation exists. Production storage, detailed audit persistence, distributed tracing, and operational metrics remain future work and have not been verified by runtime evidence here.
