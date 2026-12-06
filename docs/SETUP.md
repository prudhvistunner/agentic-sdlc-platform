# Local setup and demonstration

This milestone runs synthetic workflows only. No AI account, API key, Python, Node.js, Docker or separate database is required. Use JDK 17, Maven 3.9+, Git, and a free local port 8080. The service is local-only and unauthenticated.

## Build and run

```bash
git clone https://github.com/prudhvistunner/agentic-sdlc-platform.git
cd agentic-sdlc-platform
git checkout feature/project-foundation
java -version
mvn -version
mvn clean verify
mvn -pl orchestrator spring-boot:run
```

The commands work in PowerShell and Linux/macOS terminals. Use the submitted revision on `main` once the feature branch is merged. Stop the server with Ctrl+C. H2 stores local data under the process working directory's `data/orchestrator` folder. Tests use in-memory databases.

## Windows PowerShell (second terminal)

```powershell
$base = 'http://127.0.0.1:8080/api/v1/workflows'
Invoke-RestMethod 'http://127.0.0.1:8080/actuator/health'
$body = @{ name='Synthetic diamond'; originalRequirement='Build a URL shortener'; scenarioType='GREENFIELD' } | ConvertTo-Json
$w = Invoke-RestMethod -Method Post -Uri $base -ContentType 'application/json' -Body $body
$id = $w.id
Invoke-RestMethod -Method Post -Uri "$base/$id/execution/demo"
Invoke-RestMethod -Uri "$base/$id/execution/graph" | ConvertTo-Json -Depth 10
Invoke-RestMethod -Uri "$base/$id/execution/progress" | ConvertTo-Json -Depth 10
```

## Linux/macOS (second terminal)

```bash
base=http://127.0.0.1:8080/api/v1/workflows
curl -fsS http://127.0.0.1:8080/actuator/health
curl -fsS -X POST "$base" -H 'Content-Type: application/json' -d '{"name":"Synthetic diamond","originalRequirement":"Build a URL shortener","scenarioType":"GREENFIELD"}'
# Copy the id from the JSON response into the next line.
id=REPLACE_WITH_WORKFLOW_ID
curl -fsS -X POST "$base/$id/execution/demo"
curl -fsS "$base/$id/execution/graph"
curl -fsS "$base/$id/execution/progress"
```

Repeat progress inspection until terminal. A successful run ends in COMPLETED with five SUCCEEDED tasks. To demonstrate failure, create a fresh workflow with originalRequirement starting with `[synthetic-failure]`, then repeat the demo. The TESTING task fails and unfinished tasks are blocked or invalidated. The join cannot succeed. Cancel an active workflow with POST `/api/v1/workflows/{id}/execution/cancel`; already-dispatched work can finish but its late result is not accepted.

The demo does not generate a URL shortener or invoke AI. Real agent execution and the three engineering scenarios are not yet available. Do not expose the orchestrator to the internet; authentication, tenant isolation, execution sandboxing and resource budgets must be implemented before external access.
