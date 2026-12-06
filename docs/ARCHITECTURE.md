# Architecture

## Current scope

The initial implementation provides a Spring Boot Maven foundation for the orchestrator only. It does not yet contain agents or a workflow engine.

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

The workflow and task lifecycle services define explicit allowed transitions and reject terminal or illegal transitions. The workflow service is transactional and supports creation and inspection without scheduling or executing work.

Task dependencies are persisted with duplicate and self-dependency constraints. Domain validation rejects cross-workflow dependencies. This is persisted dependency state only; it is not a dependency graph executor or DAG scheduler.

## Persistence and observability

Initial persistence uses file-based H2 for the orchestrator. Tests use isolated in-memory H2. Actuator currently exposes only health and info. Production storage, detailed audit persistence, distributed tracing, and operational metrics remain future implementation work and have not been validated here.
