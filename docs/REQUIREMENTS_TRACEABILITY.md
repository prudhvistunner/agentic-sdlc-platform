# Requirements traceability | delivery snapshot

Evidence is scoped to the actual local prototype and dated 7 December 2026. Tests and fixture demonstrations are distinct from authenticated Copilot execution. See [delivery evidence](DELIVERY_EVIDENCE.md).

| Capability | Implementation and demonstrated boundary |
|---|---|
| Requirement analysis and ambiguity resolution | Live analysis, five-question ambiguous clarification, persistent normalized requirements and versions |
| Decomposition and architecture | Live structured task graphs, API/data-flow/ADR proposals, strict coverage and cycle checks |
| Brownfield reasoning | Selected Java source paths/hash and exact evidence; no complete implementation of brownfield change |
| Dynamic replanning | Live pre-execution source change from overwrite to first-write-wins; V1 to V2, 11 to 13 tasks, new approval pending |
| Dependency enforcement and parallelism | Synthetic scheduler integration suite; real 5-node verification graph with overlapping branches and join; actual task drafting starts in dependency order |
| AI implementation / context | Live 36-file batch generation; separate greenfield T1 generated 3 files, T2 ready; complete per-task implementation and validation not demonstrated |
| Human approvals / governance | Plan/version/fingerprint gate, stale/duplicate rejection; explicit reviewed build consent and separate prototype handoff approval |
| Code, tests, documentation | Runnable reviewed target and generated test/docs; original 36-file manifest preserved |
| Functional URL shortener | Creation, redirect, expiry, metadata, deletion, analytics, validation, auth, rate limiting, health and metrics |
| Automated validation | 112 orchestrator, 35 target tests; independent 5-test security probe; README structural check only |
| Reliability / recovery | Live planning recovered after two rejected AI responses, duplicate retry rejected; safe-stop and candidate rejection tested; no actual deployment rollback |
| Audit and metrics | Persistent stage histories, IDs, source hashes, approvals, build evidence and stage success rates; build recovery metric only, full workflow completion latency and actual rollback frequency not measured |
| Performance | 100k seeded links, 6k mixed requests, zero unexpected, redirect p95 5.20 ms; sustained successful redirect throughput not established |
| Release readiness | Exact source ZIP approved for local prototype; full release authorization deliberately false |
| Three scenarios | Ambiguous through handoff; brownfield through replanning; greenfield through T1 draft; not three full end-to-end runs |
| Setup and engineering summary | Root README, setup, architecture/DFD, evidence and this traceability map; specialist phase notes retained |

## Scope and limitations

The system is a single-node local prototype. It does not provide automatic deployment, production RBAC, comprehensive vulnerability scanning, live rollback or automatic replanning of running tasks. The synthetic graph is not evidence of execution of real AI-planned implementation tasks. Generated source and build files require independent review and explicit execution consent. Full release is intentionally blocked. The source ZIP handoff does not imply production readiness.
