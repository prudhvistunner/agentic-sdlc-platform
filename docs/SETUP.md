# Local setup and demonstration

**Delivery update — 7 December 2026.** Start with the independent target and fresh-clone checks below; the phase-specific commands afterward document optional live orchestration. Use newly created workflow IDs, not the original evidence IDs. The original H2 state is intentionally not distributed.

## Fresh clone and validated target (Windows PowerShell)

```powershell
git clone --branch feature/project-foundation https://github.com/prudhvistunner/agentic-sdlc-platform.git
cd agentic-sdlc-platform
java -version
mvn -version
mvn -pl orchestrator clean verify
Push-Location url-shortener
mvn clean verify "-Dapp.security.username=admin" "-Dapp.security.password=test-password"
Pop-Location
```

Java 17 and Maven 3.9.x are recommended. Maven may download dependencies. The orchestrator defaults to loopback port 8080, target to 8081. The root build does not include the separate target. In a second terminal (target directory), set credentials without logging them:

```powershell
cd url-shortener
$env:APP_SECURITY_USERNAME = "admin"
$secret = Read-Host "Choose local password" -AsSecureString
$env:APP_SECURITY_PASSWORD = [System.Net.NetworkCredential]::new("", $secret).Password
mvn spring-boot:run
```

In a third terminal, run `Invoke-RestMethod http://127.0.0.1:8081/actuator/health`, then use `curl.exe -u admin` (prompts for password) with the API examples in the target README. To repeat the local load test, stop target, set a fresh H2 URL using `$env:SPRING_DATASOURCE_URL = "jdbc:h2:file:./data/perf-" + [guid]::NewGuid().ToString("N")`, start with `mvn spring-boot:run "-Dspring-boot.run.profiles=seed"`, wait for the 100,000-row seed completion, and run `java -cp "target/test-classes;target/classes" com.example.shortener.LoadGenerator http://localhost:8081 target/seed-codes.txt 100 60` from another target-directory terminal after test compilation. Do not reseed an existing database. See [observed results](DELIVERY_EVIDENCE.md).

**Security:** Do not expose either local listener, share operator tokens, commit runtime state, or run unreviewed generated code. The target runs without Copilot; live AI operations require a separately installed and authenticated Copilot CLI.

The dependency scheduler remains synthetic. Opt-in AI analysis, planning and approved batch source generation use the real AI provider. No AI account, API key, Python, Node.js, Docker or separate database is required for the default application and tests. Optional AI connectivity requires an authenticated Copilot CLI. Use JDK 17, Maven 3.9+, Git, and a free local port 8080. The service is local-only; approval and generation endpoints require a local operator token.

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

The demo does not generate a URL shortener or invoke AI. Real requirement analysis is available separately; approved source artifact generation is available separately; real dependency-driven task execution and the three complete scenarios are not yet available. Do not expose the orchestrator to the internet; authentication, tenant isolation, execution sandboxing and resource budgets must be implemented before external access.

## Optional Copilot CLI connectivity check

Install and authenticate the GitHub Copilot CLI following [GitHub's CLI documentation](https://docs.github.com/en/copilot/concepts/copilot-surfaces/copilot-cli). Use a trusted, clean CLI configuration without enabled custom plugins, hooks or MCP servers. Inspect `copilot --help` for the installed version and confirm these options are supported: `--prompt`, `--silent`, `--no-ask-user`, `--disable-builtin-mcps`, `--disable-mcp-server`, `--no-custom-instructions`, `--no-auto-update`, `--disallow-temp-dir`, `--available-tools`, `--deny-tool`. See the [command reference](https://docs.github.com/en/copilot/reference/copilot-cli-reference/cli-command-reference). If your CLI rejects a restriction, stop and update or review the version; never remove the restriction to make the smoke test pass.

Windows PowerShell (from repository root):

```powershell
copilot --version
$cli = Get-Command copilot -CommandType Application -ErrorAction SilentlyContinue
$env:AGENTIC_AI_EXECUTABLE = if ($cli) { $cli.Source } else { "$env:LOCALAPPDATA\GitHubCopilotCLI\copilot.exe" }
if (-not (Test-Path $env:AGENTIC_AI_EXECUTABLE)) { throw 'Set AGENTIC_AI_EXECUTABLE to your installed copilot.exe path' }
mvn -pl orchestrator spring-boot:run "-Dspring-boot.run.arguments=--spring.main.web-application-type=none --spring.datasource.url=jdbc:h2:mem:ai-smoke --agentic.ai.enabled=true --agentic.ai.smoke-test=true"
```

Linux/macOS (from repository root):

```bash
copilot --version
export AGENTIC_AI_EXECUTABLE="$(command -v copilot)"
mvn -pl orchestrator spring-boot:run '-Dspring-boot.run.arguments=--spring.main.web-application-type=none --spring.datasource.url=jdbc:h2:mem:ai-smoke --agentic.ai.enabled=true --agentic.ai.smoke-test=true'
```

On Windows configure the real `copilot.exe`, not a `.cmd`, `.bat` or `.ps1` shim. The smoke command uses an isolated in-memory H2 database, starts without a web server and should print `AI_SMOKE_TEST_PASSED` before exiting. It sends one fixed prompt to the authenticated CLI and may consume subscription usage. If it fails, inspect the sanitized failure category, installed CLI help and authentication state; do not relax permission restrictions. The normal server remains disabled for AI by default.

Optional configuration (Spring Boot environment variable naming removes hyphens):

| Property | Environment variable | Default |
|---|---|---|
| `agentic.ai.enabled` | `AGENTIC_AI_ENABLED` | false |
| `agentic.ai.executable` | `AGENTIC_AI_EXECUTABLE` | copilot |
| `agentic.ai.model` | `AGENTIC_AI_MODEL` | CLI-selected |
| `agentic.ai.working-directory` | `AGENTIC_AI_WORKINGDIRECTORY` | OS temp/agentic-sdlc-ai |
| `agentic.ai.copilot-home` | `AGENTIC_AI_COPILOTHOME` | CLI default/inherited |
| `agentic.ai.timeout` | `AGENTIC_AI_TIMEOUT` | 120s |
| `agentic.ai.max-concurrent` | `AGENTIC_AI_MAXCONCURRENT` | 2 |
| `agentic.ai.max-prompt-bytes` | `AGENTIC_AI_MAXPROMPTBYTES` | 8000 |
| `agentic.ai.max-output-bytes` | `AGENTIC_AI_MAXOUTPUTBYTES` | 262144 per stream |
| `agentic.ai.disabled-mcp-servers` | `AGENTIC_AI_DISABLEDMCPSERVERS` | none; built-ins and computer-use separately disabled |
| `agentic.ai.smoke-test` | `AGENTIC_AI_SMOKETEST` | false |

Use an absolute executable path and a trusted working directory outside any Git repository. A separate, authenticated `COPILOT_HOME` can isolate CLI configuration; manually disable plugins, hooks and custom MCP servers in that profile. The allowlist limits model tool availability but does not sandbox the executable or prevent all CLI initialization side effects. Prompts passed as process arguments may be visible to local process inspection or retained by the CLI/provider. No secrets should be sent. No real provider calls are made during default Maven tests.

## Real requirement analysis

After the connectivity check, start the server with AI enabled. Each analysis/clarification POST makes one real CLI call; it can take up to the configured timeout and consume Copilot usage. The standard Maven suite uses an offline fixture. Use only authorized, non-sensitive sample requirements.

Windows PowerShell, first terminal (repository root):

```powershell
$cli = Get-Command copilot -CommandType Application -ErrorAction SilentlyContinue
$env:AGENTIC_AI_EXECUTABLE = if ($cli) { $cli.Source } else { "$env:LOCALAPPDATA\GitHubCopilotCLI\copilot.exe" }
if (-not (Test-Path $env:AGENTIC_AI_EXECUTABLE)) { throw 'Set AGENTIC_AI_EXECUTABLE to your installed copilot.exe path' }
$env:AGENTIC_AI_ENABLED = 'true'
mvn -pl orchestrator spring-boot:run "-Dspring-boot.run.jvmArguments=-Djdk.lang.Process.allowAmbiguousCommands=false"
```

Second terminal:

```powershell
$base = 'http://127.0.0.1:8080/api/v1/workflows'
$body = @{name='URL shortener analysis'; originalRequirement='Build a fast, secure, enterprise-ready URL shortener'; scenarioType='AMBIGUOUS'} | ConvertTo-Json
$w = Invoke-RestMethod -Method Post -Uri $base -ContentType 'application/json' -Body $body
$uri = "$base/$($w.id)/requirements"
$a = Invoke-RestMethod -Method Post -Uri "$uri/analyze"
$a | ConvertTo-Json -Depth 20
```

If the workflow is AWAITING_CLARIFICATION, answer every question in order. The following collects answers interactively; it does not invent answers:

```powershell
$questions = @($a.rounds[-1].analysis.clarificationQuestions)
$answers = @($questions | ForEach-Object { Read-Host $_ })
$body = @{requirementVersion=$a.requirementVersion; answers=$answers} | ConvertTo-Json
$a = Invoke-RestMethod -Method Post -Uri "$uri/clarify" -ContentType 'application/json' -Body $body
$a | ConvertTo-Json -Depth 20
Invoke-RestMethod -Uri "$uri/analysis" | ConvertTo-Json -Depth 20
```

Repeat only if the workflow remains AWAITING_CLARIFICATION. At most two clarification submissions are allowed after initial analysis; unresolved material ambiguity after three successful analysis rounds causes SAFE_STOPPED. PLANNING means requirement analysis is finished, not that a plan or URL shortener exists.

Linux/macOS, first terminal:

```bash
export AGENTIC_AI_EXECUTABLE="$(command -v copilot)"
export AGENTIC_AI_ENABLED=true
mvn -pl orchestrator spring-boot:run
```

Second terminal:

```bash
base=http://127.0.0.1:8080/api/v1/workflows
curl -fsS -X POST "$base" -H 'Content-Type: application/json' -d '{"name":"URL shortener analysis","originalRequirement":"Build a fast, secure, enterprise-ready URL shortener","scenarioType":"AMBIGUOUS"}'
# Copy returned workflow id.
id=REPLACE_WITH_WORKFLOW_ID
curl -fsS -X POST "$base/$id/requirements/analyze"
curl -fsS "$base/$id/requirements/analysis"
# If clarification is required, replace version and answer array with actual values, one answer per question.
curl -fsS -X POST "$base/$id/requirements/clarify" -H 'Content-Type: application/json' -d '{"requirementVersion":1,"answers":["REPLACE_WITH_ACTUAL_ANSWER"]}'
```

Disabled or unavailable providers return a sanitized error. Invalid model JSON is rejected, not silently repaired; failed analysis is terminal in this phase. Inspect the persisted history with GET /requirements/analysis and create a fresh workflow to try again. No automatic retries are implemented. Input plus cumulative clarification history must fit the configured prompt byte budget; oversized requests are rejected before changing state. Analysis POSTs are synchronous; concurrent calls are bounded by the provider. The synthetic execution endpoint is intentionally blocked on AI-analyzed workflows until governed planning is implemented. Do not expose this unauthenticated service publicly.


## Generate an architecture and task proposal (Phase 5A)

Use a successfully analyzed GREENFIELD workflow, or an AMBIGUOUS workflow clarified as new development, in PLANNING status. Keep the existing H2 database and restart from the same project directory. Use the AI-enabled startup above. On Windows, the JVM argument shown above supports stricter process argument handling; the successful live clarification used this option and the absolute executable path. The root cause of the earlier CLI failure was not isolated.

PowerShell (second terminal):

```powershell
$base = 'http://127.0.0.1:8080/api/v1/workflows'
$id = 'REPLACE_WITH_EXISTING_PLANNING_WORKFLOW_ID'
$plan = Invoke-RestMethod -Method Post -Uri "$base/$id/planning/generate"
$plan | ConvertTo-Json -Depth 30
Invoke-RestMethod -Uri "$base/$id/planning" | ConvertTo-Json -Depth 30
```

Linux/macOS:

```bash
base=http://127.0.0.1:8080/api/v1/workflows
id=REPLACE_WITH_EXISTING_PLANNING_WORKFLOW_ID
curl -fsS -X POST "$base/$id/planning/generate"
curl -fsS "$base/$id/planning"
```

A successful response is AWAITING_APPROVAL. Inspect `attempts[-1].proposal.tasks`, including `dependsOn` and one-based acceptance-criteria references. These are proposals, not runnable tasks; the existing execution graph endpoint does not show them until a later approval/registration implementation. There is deliberately no approval or execution action in this milestone. Duplicate proposals for the same version are rejected. Failure is terminal; inspect GET /planning before creating a fresh workflow. Explicit BROWNFIELD planning requires the selected-source configuration below. Do not submit confidential data.

## Brownfield source inspection (Phase 5B)

Use a trusted local, static source directory containing only code you are authorized to send to your configured AI provider. Selected files are transmitted to the provider and persisted in the local H2 workflow database. Do not select proprietary or secret-bearing code. This is not a recursive scanner. The included fixture is a small inspection input only, not a runnable URL shortener.

Windows PowerShell from the repository root, with the application stopped:

```powershell
$env:AGENTIC_AI_EXECUTABLE = "$env:LOCALAPPDATA\GitHubCopilotCLI\copilot.exe"
$env:AGENTIC_AI_ENABLED = "true"
$env:AGENTIC_BROWNFIELD_ROOT = (Resolve-Path .\scenarios\brownfield-source-fixture).Path
$env:AGENTIC_BROWNFIELD_FILES = "src/main/java/demo/LinkService.java,src/main/java/demo/RedirectController.java"
mvn -pl orchestrator spring-boot:run "-Dspring-boot.run.jvmArguments=-Djdk.lang.Process.allowAmbiguousCommands=false"
```

Linux/macOS:

```bash
export AGENTIC_AI_ENABLED=true
export AGENTIC_AI_EXECUTABLE="$(command -v copilot)"
export AGENTIC_BROWNFIELD_ROOT="$(pwd)/scenarios/brownfield-source-fixture"
export AGENTIC_BROWNFIELD_FILES='src/main/java/demo/LinkService.java,src/main/java/demo/RedirectController.java'
mvn -pl orchestrator spring-boot:run
```

Create a BROWNFIELD workflow with an explicit scoped requirement such as: `Enhance the existing Java URL shortener to support optional expiration, return 410 when expired, preserve 302 redirects and 404 for unknown codes, and add tests. Keep existing technologies and public API. Local prototype only.` Run the requirement-analysis endpoint, answer any clarifications, then when the status is PLANNING call the existing planning/generate endpoint. Inspect `attempts[-1].sourceFiles` and `attempts[-1].proposal.sourceFindings`. The path and SHA-256 identify the exact input; each quoted evidence excerpt is validated against its snapshot. The model's interpretation still requires human review.

Up to eight selected files and 16,000 source bytes are allowed; the entire prompt must fit the configured AI prompt limit (8,000 bytes by default). Select fewer/smaller files if it does not fit. No silent truncation, arbitrary request-selected paths, or external commands are supported. Unset the two brownfield environment variables after the demonstration. No approvals, writes to target code, or task execution are available in this phase.

## Phase 6 approval demonstration (PowerShell)

Before starting the server, generate a token in Terminal 1 and keep it in the current shell. Do not paste the token into a chat or commit it. Copy it privately to Terminal 2 or use the same process environment. For example, use `$env:AGENTIC_GOVERNANCE_TOKEN = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')`; displaying the token locally is only for copying it between your terminals. Set the Copilot absolute executable, enable AI and preserve the brownfield selection when testing brownfield plans. Start Spring Boot with the existing Windows JVM argument configuration.

In Terminal 2, set `$token = Read-Host 'Local operator token'` (input is visible in PowerShell 5.1); alternatively enter it with `-AsSecureString` and convert it locally. Then:

```powershell
$headers = @{ 'X-Operator-Token' = $token }
$base = 'http://localhost:8080/api/v1/workflows'
$id = '<existing planned workflow UUID>'
$review = Invoke-RestMethod -Uri "$base/$id/approval" -Headers $headers
$review | ConvertTo-Json -Depth 20
```

Inspect the actual proposal via the existing planning endpoint before deciding. Only if you accept it, submit:

```powershell
$body = @{
  planningAttemptId = $review.planningAttemptId
  requirementVersion = $review.requirementVersion
  planVersion = $review.planVersion
  fingerprint = $review.fingerprint
  decision = 'APPROVE'
  rationale = 'Reviewed prototype scope and risks; authorize implementation planning only. Release requires separate approval.'
} | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri "$base/$id/approval" -Headers $headers -ContentType 'application/json' -Body $body | ConvertTo-Json -Depth 20
```

Expected `approvalStatus=APPROVED`, `workflowStatus=AWAITING_APPROVAL`, `executionEnabled=false`. Use REJECT with a rationale on a separate plan to test rejection. Missing token is 401, disabled/unconfigured token is 503, stale/duplicate approval or changed selected source is 409 (unreadable/invalid source selection can return 400). The plan stays blocked from execution. Do not clear H2 files or repeat an accepted decision.

## Approved source artifact generation (Phase 7A)

Use a previously reviewed and APPROVED greenfield or clarified greenfield plan. The local operator token is required for generation and download. Windows PowerShell from the repository root (first terminal):

```powershell
$env:AGENTIC_AI_EXECUTABLE = "$env:LOCALAPPDATA\GitHubCopilotCLI\copilot.exe"
$env:AGENTIC_AI_ENABLED = "true"
$env:AGENTIC_AI_TIMEOUT = "300s"
$env:AGENTIC_AI_MAXPROMPTBYTES = "12000"
$env:AGENTIC_GOVERNANCE_TOKEN = [guid]::NewGuid().ToString("N") + [guid]::NewGuid().ToString("N")
# Transfer the new token privately to the second terminal; do not paste it into logs or chat.
mvn -pl orchestrator spring-boot:run "-Dspring-boot.run.jvmArguments=-Djdk.lang.Process.allowAmbiguousCommands=false"
```

Second terminal:

```powershell
$base = 'http://127.0.0.1:8080/api/v1/workflows'
$id = Read-Host 'Approved workflow ID'
$secret = Read-Host 'Local operator token' -AsSecureString
$headers = @{ 'X-Operator-Token' = [System.Net.NetworkCredential]::new('', $secret).Password }
$g = Invoke-RestMethod -Method Post -Uri "$base/$id/generation" -Headers $headers -TimeoutSec 360
$g | ConvertTo-Json -Depth 20
$out = Join-Path $env:USERPROFILE "generated-$id.zip"
Invoke-WebRequest -UseBasicParsing -Uri "$base/$id/generation/archive" -Headers $headers -OutFile $out
```

Expected generation state: GENERATED; workflow state: VALIDATING. The file list and SHA-256 hashes are derived by the server; buildVerified and releaseAuthorized remain false. Use an empty review directory outside the repository for extraction. Do not build or run generated source until its POM, configuration, code, and tests are reviewed. Treat generated Maven scripts and Java source as untrusted executable input, regardless of path validation. No automatic build execution, deployment, or publish is performed. On failure inspect the authenticated GET `/generation`; do not repeat POST against a failed plan. Use a fresh workflow for a subsequent attempt. Existing approval decisions are persisted, so a token rotation does not require re-approval. The existing synthetic cancellation endpoint is restricted to synthetic workflows. A restart safe-stops interrupted generation without replay; persisted generated artifacts awaiting validation survive restart. The CLI call is synchronous and can consume AI credits.

### Reviewed target validation (Phase 7B)

From the repository root, with Spring Boot stopped, set the following in PowerShell 5.1. This runs only after explicitly authorizing the reviewed artifact fingerprint. Review the target's Java files, tests, and POM before enabling. Use a disposable environment for untrusted code.

```powershell
$env:AGENTIC_VALIDATION_SOURCE = (Resolve-Path .\url-shortener).Path
$env:AGENTIC_VALIDATION_MAVEN_HOME = Split-Path (Split-Path (Get-Command mvn.cmd -ErrorAction Stop).Source -Parent) -Parent
$env:AGENTIC_VALIDATION_ENABLED = 'true'
$env:AGENTIC_VALIDATION_TIMEOUT_SECONDS = '600'
# Optional: a disposable Maven repository (not your private/shared cache).
# $env:AGENTIC_VALIDATION_MAVEN_REPO = 'C:\temp\agentic-validation-m2'
```

Keep the existing AI and operator-token configuration. Use a fresh token on restart. Start the orchestrator using the Windows JVM argument configuration in the earlier setup instructions. In a second terminal, use the operator headers and the workflow ID of the existing generated artifact. GET `/api/v1/workflows/{id}/validation/review` returns original and reviewed fingerprints and changed paths. POST `/api/v1/workflows/{id}/validation` with `generationId`, `reviewedFingerprint` and `reviewedForExecution: true` explicitly approves execution of that exact snapshot. GET `/api/v1/workflows/{id}/validation` returns persistent history including actual process exit status, Surefire counts and a bounded output tail. Build uses a fresh temp directory, separate Maven settings, and an isolated repository by default; first-time Maven dependency resolution requires access to Maven Central. Retain the returned workspace for troubleshooting; remove it manually when no longer needed. Never share logs containing private values. The generated target is a separate Maven project, not a root aggregator module.


## Later-stage orchestration (delivery snapshot)

For actual AI calls use `AGENTIC_AI_TIMEOUT=300s` and `AGENTIC_AI_MAXPROMPTBYTES=12000` in the orchestrator process environment, and the absolute installed CLI path. Configure `AGENTIC_GOVERNANCE_TOKEN` before server startup. In the API terminal transfer it privately: `$secret = Read-Host 'Enter operator token' -AsSecureString`; `$headers = @{'X-Operator-Token'=[System.Net.NetworkCredential]::new('', $secret).Password.Trim()}`. Do not print or share the token. The AI provider and validation processes are bounded local processes, not OS sandboxes.

The following paths are relative to `$base/$id` (base = `http://127.0.0.1:8080/api/v1/workflows`). Use actual returned IDs and fingerprints.

| Action | Route and request |
|---|---|
| Plan retry | POST `/planning/retry` with failed `planningAttemptId`, `requirementVersion`, `planVersion`; then POST `/planning/generate` once. [Retry rules](PLANNING_RETRY.md). |
| Brownfield source drift | POST `/planning/source-replan` with current `planningAttemptId`, `requirementVersion`, `planVersion`, `rationale`; then generate and review the new plan. [Procedure](SOURCE_REPLANNING.md). |
| Task-draft start | POST `/task-drafts` with approved `planningAttemptId`, `requirementVersion`, `planVersion`, `fingerprint`, `authorizeDrafting=true`. |
| Task advance | POST `/task-drafts/advance` with `runId` and `taskId` matching `nextTaskId`; inspect each response, stop on safe-stop/failure. |
| Finalize candidate | POST `/task-drafts/finalize` with `runId`, `acceptUnvalidatedCandidate=true`; only when non-release drafts are complete. Export `/generation/archive`; review separately before executing. |
| Performance evidence | POST `/evidence/performance` with `buildId`, `reviewedFingerprint`, `seededLinks`, `scheduledRps`, `scheduledSeconds`, actual six-line `transcript`, `operatorAttests=true`. |
| Verification | POST `/verification` with `buildId`, `reviewedFingerprint`, `authorizeProbeExecution=true`; use timeout 660s if configured deadline 600s. Harness is specific to reviewed target. |
| Handoff review | GET `/handoff/review?verificationId=<actual ID>`. |
| Handoff approval | POST `/handoff` with `buildId`, `verificationId`, `fingerprint`, `reviewDigest`, `decision`, `rationale`, `acceptPrototypeLimitations=true` only if accepted. |
| Handoff archive | GET `/handoff/archive?verificationId=<actual ID>` after approval. |
| Consolidated report | GET `/evidence`; inspect `events`, `builds`, `performanceEvidence`, `verificationRuns`, `prototypeHandoffDecisions`, `taskDraftRuns`, `metrics`. |

See [task drafting](TASK_DRAFT_EXECUTION.md), [verification](VERIFICATION_DAG.md), [handoff](PROTOTYPE_HANDOFF.md) and [evidence](WORKFLOW_EVIDENCE.md) for exact scope, constraints and response behavior. The reviewed target is already runnable without recreating an AI-generated candidate. A new AI generation may have different paths and content; never force-match its manifest to the bundled target. Extract it into a dedicated review folder and configure that folder for validation; do not overwrite the approved target. The original verification probe is not generic to every generated project.
