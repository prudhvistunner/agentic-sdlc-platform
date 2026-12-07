# Requirements Traceability

All listed capabilities are proposed capabilities for the platform. Status is based on repository implementation evidence only.

Status meanings:

- `NOT_IMPLEMENTED`: No corresponding implementation exists.
- `PARTIAL_IMPLEMENTED`: Limited implementation exists but the complete capability is not available.
- `IMPLEMENTED_NOT_VERIFIED`: Source implementation exists, but repository build/test success has not been evidenced by an approved Maven run.

| Capability ID | Capability | Status | Evidence / validation |
|---|---|---|---|
| RU-001 | Requirement understanding | PARTIAL_IMPLEMENTED | The opt-in AI requirement agent validates structured output and persists normalized requirements; live analysis verified on the clarified new-development scenario. Full scenario execution pending. |
| AR-001 | Ambiguity resolution | PARTIAL_IMPLEMENTED | Live versioned clarification reached PLANNING with five answers and no remaining questions; complete ambiguous engineering scenario pending. |
| TD-001 | Task decomposition | PARTIAL_IMPLEMENTED | AI proposes dependency-linked tasks; schema, graph and acceptance mapping validated. Human approval, registration and execution pending. |
| BC-001 | Brownfield codebase reasoning | PARTIAL_IMPLEMENTED | Operator-selected source snapshot with hashes, AI findings and exact excerpt validation; full repository understanding and actual brownfield execution pending. |
| DG-001 | Dependency graph | IMPLEMENTED_NOT_VERIFIED | Immutable Kahn graph with hash-based edge deduplication, immediate and transitive traversal; local graph tests. |
| EG-001 | Entry and exit gates | PARTIAL_IMPLEMENTED | Synthetic gates enforce eligibility, persisted prerequisites, attempt limits, low-risk-only policy, result identity, output and evidence markers; real artifact and approval verification pending. |
| EP-001 | Sequential and parallel execution | IMPLEMENTED_NOT_VERIFIED | Bounded local executor and round-robin ready-workflow queue; concurrency regression tests. |
| SY-001 | Synchronization | IMPLEMENTED_NOT_VERIFIED | Incremental prerequisite counters release work after committed results; independent persisted prerequisite checks. |
| PW-001 | Persistent workflow state | IMPLEMENTED_NOT_VERIFIED | Durable H2 state, optimistic locking, short transactions and startup safe-stop; no automatic replay. |
| XC-001 | Cross-stage context | PARTIAL_IMPLEMENTED | Committed synthetic upstream outputs transfer to dependent tasks; real agent context and versioned decision integration pending. |
| DL-001 | Decision lineage | PARTIAL_IMPLEMENTED | Proposed architecture decisions and planning context persist with plan version and source-analysis correlation; full lineage and audit pending. |
| HA-001 | Human approvals | NOT_IMPLEMENTED | No approval domain, API, or enforcement is implemented. |
| BR-001 | Bounded retries | PARTIAL_IMPLEMENTED | WorkflowTask validates and bounds additional retry attempts, but no retry scheduler or execution policy is implemented. |
| FB-001 | Fallback | NOT_IMPLEMENTED | No fallback policy or implementation is present. |
| RB-001 | Rollback | PARTIAL_IMPLEMENTED | ROLLED_BACK task and workflow states and timestamps exist, but no rollback executor or compensation mechanism is implemented. |
| SS-001 | Safe-stop | PARTIAL_IMPLEMENTED | Local transactional cancellation, failure cleanup and startup reconciliation; actual tool cancellation and compensation pending. |
| SCC-001 | Security, compliance and change control | PARTIAL_IMPLEMENTED | Low-risk-only synthetic gate; optional restricted AI transport is separate from workflow execution. Full policy, OS isolation and change control pending. |
| AL-001 | Audit logging and traceability | NOT_IMPLEMENTED | No audit event model or logging implementation is present. |
| MET-001 | Success rate, retry and rollback frequency | NOT_IMPLEMENTED | No metrics collection or reporting implementation is present. |
| MET-002 | MTTR and end-to-end latency | NOT_IMPLEMENTED | No timing or MTTR measurement implementation is present. |
| DR-001 | Dynamic replanning | NOT_IMPLEMENTED | No replanning logic is implemented. |
| AI-001 | AI transport | IMPLEMENTED_NOT_VERIFIED | Provider abstraction, restricted CLI adapter, fixed opt-in smoke test and offline subprocess tests. Live Copilot CLI connectivity from Java was verified for Phase 4.1. |
| GEN-001 | Code, API and schema generation | PARTIAL_IMPLEMENTED | Phase 7A produces bounded source artifacts from an approved plan; live generated code and build require validation. |
| TEST-001 | Unit and integration testing | IMPLEMENTED_NOT_VERIFIED | Existing and new regression test sources; rerun Maven after applying replacement files. |
| RD-001 | Documentation and release readiness | NOT_IMPLEMENTED | The architecture and traceability documents exist, but release-readiness workflow and validation are not implemented. |
| SCN-001 | Greenfield, brownfield and ambiguous scenarios | NOT_IMPLEMENTED | No scenario engine or scenario-specific workflows are implemented. |
| RISK-001 | Risks, assumptions, limitations and trade-offs | PARTIAL_IMPLEMENTED | Requirement analysis and Phase 5A proposals capture risks and architecture trade-offs; final engineering outcome pending. |

## Validation status

A previous local build had 42 passing tests. That result predates this scheduler hardening and does not validate the new source. Run `mvn clean verify` after applying the changes and record the actual test counts. The replacement production source was compiled with Java 17 compatibility and manually smoke-tested against the supplied runtime dependencies with in-memory H2: health, successful diamond, controlled failure, eight concurrent successful synthetic workflows, a 110-task plan alongside a competing workflow, medium-risk rejection, persisted prerequisite rejection and restart reconciliation. These checks do not replace the Maven suite.

Phase 4.1 validation: production sources compiled with `javac --release 17` using the supplied runtime dependencies. A standalone local subprocess harness exercised successful responses, disabled mode, missing executable, authentication/quota/nonzero errors, empty responses, output bounds, dual-stream draining, timeout, interruption, concurrency limits and prompt bounds. Spring Boot configuration binding and the smoke runner were exercised with a local fixture returning `AGENT_READY`. This does not establish live Copilot authentication or permission behavior. Run the full Maven suite and real CLI smoke test locally before marking the transport verified.

Phase 4.1 local evidence supplied by the developer: 57 tests passed with zero failures, errors or skips; authenticated CLI smoke test passed (one observed provider duration 4738 ms). This predates Phase 4.2. Phase 4.2 production source compiled with Java 17 compatibility using bundled runtime dependencies. Spring Boot/H2 REST checks with a deterministic local executable fixture passed for clear analysis, clarification history, stale clarification rejection, duplicate analysis rejection, invalid JSON failure, synthetic bypass rejection and a separate synthetic workflow completion. These checks are not a live AI analysis or a full Maven test run. Nine new regression test methods were added; run `mvn clean verify` and perform live requirement analysis before asserting verification.


Phase 4.2 local evidence supplied by the developer: 66 tests passed with zero failures, errors or skips. An authenticated CLI analysis returned five clarification questions (11357 ms); the version 2 clarification round succeeded (12837 ms) and reached PLANNING. Earlier failed invocations were preserved. These are individual timings, not benchmarks.

Phase 5A: Java production sources compiled with `javac --release 17`. A local subprocess fixture with real Spring Boot/H2 verified successful analysis-to-proposal transition, five-task proposal persistence, duplicate rejection and synthetic bypass rejection. Seven new JUnit regression test methods are included; the complete Maven suite and live AI architecture generation have not yet been executed. Expected total is 73 tests if the prior 66 remain unchanged. No source inspection, approval or task execution is claimed.

Phase 5A live evidence supplied by the developer: a clarified requirement version 2 produced a 17-task proposal with five architecture decisions and reached AWAITING_APPROVAL; provider duration 29254 ms. The uploaded output did not include a Maven test summary. Phase 5B production code compiled with Java 17 compatibility and a Spring Boot/H2 runtime fixture verified brownfield and greenfield planning with persisted source evidence. Four additional JUnit test methods are included. Local Maven and authenticated Copilot source analysis are pending. No complete scenario or actual source modification is claimed.

### Phase 6 — approval evidence and remaining work

| Requirement | Evidence | Status |
|---|---|---|
| Explicit human decision | authenticated approval GET/POST, immutable `PlanApproval` | Implemented for plan-level decisions |
| Version-bound change control | attempt ID, requirement/plan versions and fingerprint; workflow lock; stale and duplicate rejection | Implemented |
| Brownfield source drift | selected source hash comparison on approval and admission | Implemented for selected files |
| Audit lineage | operator role, decision, timestamp, rationale, proposal identity | Implemented for approval decisions; not a full audit subsystem |
| Runtime policy enforcement | `requireApproved` admission hook used for source artifact generation; synthetic bypass blocked | Partial; real per-task executor not integrated |
| Independent release approval | permission flag only | Pending |
| Dynamic replanning | changed source rejected | Pending automatic replanning |

Runtime verification used a deterministic AI subprocess fixture and Spring Boot/H2, not an authenticated Copilot run. The complete Maven suite requires local execution.

Phase 5B and Phase 6 live evidence: selected Java files were fingerprinted and quoted in the brownfield plan; the live 17-task plan received an explicit version-bound APPROVE decision. Local Maven verification completed with 81 tests, zero failures/errors/skips after isolating brownfield environment properties in the planning tests. No real source execution was claimed.

Phase 7A: production compilation with Java 17 compatibility and local Spring Boot/H2 fixture checks exercised operator authentication, unapproved generation rejection, approved artifact generation, duplicate generation rejection, authenticated ZIP download, synthetic execution rejection, persistence across restart and synthetic cancellation rejection. The fixture output is deliberately not runnable; these checks validate the transport and governance, not the target application. Four new regression methods are included (85 tests expected, not verified). Authenticated Copilot generation and review/build of the actual target remain outstanding. The batch generation path is not real DAG execution and does not provide independent release authorization or complete greenfield/brownfield/ambiguous scenarios.

### Phase 7B validation evidence boundary

- Reviewed artifact lineage: original generated files preserved; reviewed snapshot and fingerprint tied to workflow, plan and generation versions.
- Build execution and test evidence: local Maven `clean verify` and actual Surefire counters, explicitly authorized, persisted. Live Maven validation pending until operator executes it.
- Safety: fixed command, limited environment, bounded attempts and duration; not OS isolation. Review is mandatory before enabling execution.
- Still outstanding: full real task-level DAG, independent security/functional/load validation, release authorization, dynamic re-planning, rollback and full demonstration scenarios. Do not claim them from the build result alone.
