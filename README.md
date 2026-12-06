# Agentic SDLC Engineering Platform

## Purpose

This repository is for a governed Agentic SDLC Engineering Platform. The orchestrator is intended to coordinate requirement understanding, planning, agents, tools, governance, workflow state, approvals, auditability, and controlled software delivery across greenfield, brownfield, and ambiguous scenarios.

The target application must remain separated from the orchestrator. The `url-shortener` directory is reserved for a future example application and is intentionally not implemented in this initial foundation.

## Technology stack

- Java 17
- Spring Boot 3.5.16
- Maven
- Spring Web
- Spring Validation
- Spring Data JPA
- Spring Boot Actuator
- H2 (file-based for local workflow persistence and in-memory for tests)

Python, Node.js, Lombok, and unnecessary frameworks are not used in this foundation.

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
- Architecture and requirements traceability documents

Not implemented or not yet verified:

- Agents and workflow execution engine
- Requirement decomposition and brownfield analysis
- Distributed dependency scheduling or synchronization beyond the local prototype
- Human approval and change-control workflows
- Retry, fallback, rollback, safe-stop, audit, and metrics implementations
- URL shortener target application

The complete traceability status is in `docs/REQUIREMENTS_TRACEABILITY.md`.

## Initial Maven build

Java 17 and Maven must be available in the terminal.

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

The existing prototype uses no authentication, exposes only the documented health/info Actuator endpoints, and persists workflow data in a local file-based H2 database. It is suitable for local development only; secrets, production identity, distributed persistence, audit durability, and secure deployment controls are not implemented.

Build commands must be run only with the applicable human approval required for this environment.
