# Project Service Testing and CI

Scope split
- Board internal logic: tasks and columns (`task_*`, `column_*`, `board_internal_*`).
- Surrounding logic: projects, boards without task and column internals, access/chat/invitation/notification, validation and file-security checks (`project_*`, `external_*`, `board_external_*`).

What is covered
- Use-case guardrails for invalid inputs and boundary checks.
- Validation regression cases: large payloads, empty and broken values, duplicate IDs, invalid UUID and URL strings, HTML and control-char payloads.
- Helper and transformation logic: search matching, pagination, status normalization, task analysis helpers, notify parsing, template builders, file-signature and content checks.

Local run command
- `bash scripts/ci/run-project-service-tests.sh`

CI integration
- Main workflow: `.github/workflows/ci.yml` (job `project-service-tests`).
- `project-service-tests` and `chat-service-tests` run in parallel with other microservice jobs in the same CI pipeline.
- Change-scope detection is done in the `changes` job by paths for `project-service-main/**`, `chat-service/**`, and their CI scripts/report generators in `scripts/ci/`.
- `ci-status` includes both jobs and fails the baseline if either one fails.
- Report generator: `scripts/ci/project_service_test_report.py`
- Runtime: `go test ./internal/app ./internal/adapters/http -json -count=1`
