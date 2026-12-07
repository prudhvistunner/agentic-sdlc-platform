# Agentic SDLC Engineering Platform

## Purpose

This repository is for a governed Agentic SDLC Engineering Platform. The orchestrator is intended to coordinate requirement understanding, planning, agents, tools, governance, workflow state, approvals, auditability, and controlled software delivery across greenfield, brownfield, and ambiguous scenarios.

The target application must remain separated from the orchestrator. The `url-shortener` directory is reserved for a future example application and is intentionally not implemented at this milestone.

## Technology stack

- Java 17
- Spring Boot 3.5.16
- Maven
- Spring Web
- Spring Validation
- Spring Data JPA
- Spring Boot Actuator
- H2 (file-based for local workflow persistence and in-memory for tests)

The orchestrator uses Java; the optional AI transport invokes the locally installed GitHub Copilot CLI as a separate process.

## Current implementation status

Implemented:

- Root Maven parent and aggregator POM
- Initial `orchestrator` Maven module
- Spring Boot application entry point
- Package boundaries for platform components
- File-based H2 and Actuator configuration
- Isolated in-memory H2 test configuration
- Workflow domain entities, lifecycle validators, repositories, and persistence constraints
- Requirement-preserving workflow creation and workflow/task inspection APIs
- Centralized REST error responses
- Unit and integration test sources for lifecycle, persistence, optimistic locking, and REST behavior
- Immutable dependency graph and bounded, event-driven local synthetic scheduler
- Entry/exit gates, safe-stop, restart reconciliation and upstream output propagation
- Architecture and requirements traceability documents
- Optional provider-independent AI transport with a restricted Copilot CLI adapter and opt-in connectivity smoke test
- Real requirement analysis through the AI provider, strict JSON validation and versioned human clarification history

Not implemented or not yet verified:

- Architecture/planning/implementation agents and controlled code generation
- Requirement decomposition and brownfield analysis
- Distributed dependency scheduling or synchronization beyond the local prototype
- Human approval and change-control workflows
- Execution retries, fallback, rollback, audit, and metrics implementations
- URL shortener target application

The complete traceability status is in `docs/REQUIREMENTS_TRACEABILITY.md`.

## Quick start

Java 17 and Maven must be available in the terminal. See [local setup and demonstration](docs/SETUP.md) for complete Windows and Linux/macOS instructions.

```powershell
mvn -version
mvn clean test
mvn spring-boot:run -pl orchestrator
```

The orchestrator listens on `127.0.0.1:8080`. Health is available at:

```text
http://127.0.0.1:8080/actuator/health
```

## Execution demonstration

Register and start the local synthetic A -> B -> C/D -> E demonstration:

```powershell
Invoke-RestMethod -Method Post -Uri "http://127.0.0.1:8080/api/v1/workflows/{workflowId}/execution/demo"
Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/v1/workflows/{workflowId}/execution/graph"
Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/v1/workflows/{workflowId}/execution/progress"
```

This only runs deterministic synthetic tasks. It uses a bounded local thread pool and queue, but does not execute source mutations, shell commands, external network operations, or AI agents.

## Workflow API examples

Create a workflow:

```powershell
$body = @{
  name = "Build governed API"
  originalRequirement = "Build a Java REST API with H2 persistence"
  scenarioType = "GREENFIELD"
} | ConvertTo-Json

Invoke-RestMethod -Method Post -Uri "http://127.0.0.1:8080/api/v1/workflows" `
  -ContentType "application/json" -Body $body
```

The request field is `originalRequirement`; `normalizedRequirement` is derived by the service and is returned in responses. List workflows:

```powershell
Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/v1/workflows?page=0&size=20"
```

Inspect one workflow or its tasks:

```powershell
Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/v1/workflows/{workflowId}"
Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/v1/workflows/{workflowId}/tasks"
```

Most read/analysis endpoints are local and unauthenticated; approval and artifact generation/download require an operator token. The prototype exposes only the documented health/info Actuator endpoints, and persists workflow data in a local file-based H2 database. It is suitable for local development only; secrets, production identity, distributed persistence, audit durability, and secure deployment controls are not implemented.

The included synthetic demo is deterministic; prefix the original requirement with `[synthetic-failure]` to make the testing branch fail. The scheduler stops unfinished work, preserves committed successes, and rejects late results. It does not reverse external effects.

## Optional live AI connectivity check

The AI transport is disabled by default. Follow [SETUP.md](docs/SETUP.md#optional-copilot-cli-connectivity-check) to configure and verify the local Copilot CLI. The fixed connectivity check is separate from requirement analysis and is not an unrestricted prompt API. Standard tests use local subprocess fixtures and do not require paid credits.

## Real requirement analysis (Phase 4.2)

Enable the authenticated local AI provider and submit a new workflow. See [SETUP.md](docs/SETUP.md#real-requirement-analysis) for Windows and Linux/macOS commands. The requirement agent returns normalized requirements, functional and non-functional requirements, constraints, assumptions, acceptance criteria, risks and clarification questions. Analysis and human answers are persisted per requirement version. Material ambiguities pause the workflow; a validated response with no questions moves it to PLANNING. AI outputs are proposals, not verified requirements or human approvals. This stage does not generate code or execute the plan. Synthetic demos must use separate workflows.


## AI architecture and task proposal (Phase 5A)

After live requirement analysis reaches PLANNING, use `POST /api/v1/workflows/{id}/planning/generate` to generate a structured architecture, decisions, API and data-flow proposal, and dependency-linked engineering tasks. Read the stored proposal using `GET /api/v1/workflows/{id}/planning`. The validated proposal moves the workflow to AWAITING_APPROVAL without registering or executing tasks. See [local setup](docs/SETUP.md#generate-an-architecture-and-task-proposal-phase-5a). Phase 5B adds operator-selected brownfield source inspection, Phase 6 adds approval, and Phase 7A adds bounded source artifact generation.

## Brownfield source reasoning (Phase 5B)

For an explicit BROWNFIELD workflow, configure a trusted local source root and selected Java files using [SETUP.md](docs/SETUP.md#brownfield-source-inspection-phase-5b). Planning records source paths and SHA-256 hashes, includes selected file contents in the AI prompt and validates quoted evidence against the exact captured source. No source edits or execution occur. The included inspection fixture is not a complete brownfield scenario.

### Phase 6: human plan approval (local prototype)

`GET /api/v1/workflows/{id}/approval` reviews the current proposal identity and effective permission policy. `POST` records an explicit APPROVE or REJECT decision tied to its exact requirement/plan versions, planning attempt and SHA-256 fingerprint. Both require `X-Operator-Token` with a separately configured `AGENTIC_GOVERNANCE_TOKEN` (32–256 characters). Use a random token, keep it out of Git, logs and AI prompts; do not expose the local server publicly.

All tasks require the plan-level authorization; release readiness is marked for a separate future approval. An approved plan stays `AWAITING_APPROVAL` with `approvalStatus=APPROVED` and `executionEnabled=false` until a separate authorized generation request is made. The `executionEnabled` field describes the scheduler, which still does not run AI tasks. Rejection transitions to `REJECTED`. Synthetic execution remains forbidden for AI-planned workflows. Brownfield approval rechecks the selected file fingerprints. See [setup](docs/SETUP.md) for commands.

## Phase 7A: approved source artifact generation

After explicit plan approval, call `POST /api/v1/workflows/{id}/generation` with the operator header. The batch generation agent uses the persisted requirement and plan to produce a bounded, complete Maven project proposal (production code, test code and documentation). The server checks the file format/path policy, stores the exact text and returns file SHA-256 identities. `GET /generation` reports history; `GET /generation/archive` returns the generated ZIP. All three endpoints require the operator token. See [setup](docs/SETUP.md#approved-source-artifact-generation-phase-7a).

This is generation, not autonomous execution of the dependency graph. No model-produced source, build script or Maven plugin is executed automatically. A generated artifact moves the workflow to VALIDATING, with buildVerified and releaseAuthorized false. Review generated code and build configuration before executing it in an isolated environment. Brownfield modification, task-by-task execution, build validation, independent release approval, and full scenarios remain pending.

### Reviewed URL shortener and actual build gate

`url-shortener/` contains the human-reviewed revision of the AI-generated prototype, distinct from the original immutable generation record. See [setup](docs/SETUP.md) for fingerprint-bound, operator-authorized local Maven validation and [architecture](docs/ARCHITECTURE.md) for limitations. The target is independently built, not part of the root Maven aggregator. Build success alone is not release authorization. Never run unreviewed generated code on a machine containing secrets.

### Task-scoped source drafting (optional)

See [task drafting and dependency admission](docs/TASK_DRAFT_EXECUTION.md) for the new-project lane, its gates, recovery behavior, and validation limits.
