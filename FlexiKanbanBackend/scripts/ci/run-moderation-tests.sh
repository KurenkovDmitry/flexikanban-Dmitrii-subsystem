#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REPORT_DIR="${RUNNER_TEMP:-/tmp}/moderation-ci"
JSON_REPORT="${REPORT_DIR}/go-test-report.jsonl"
STDERR_REPORT="${REPORT_DIR}/go-test-stderr.log"
GO_BUILD_CACHE="${REPORT_DIR}/go-build-cache"

mkdir -p "${REPORT_DIR}" "${GO_BUILD_CACHE}"
: > "${JSON_REPORT}"
: > "${STDERR_REPORT}"

set +e
(
  cd "${ROOT_DIR}/moderation-service"
  GOCACHE="${GO_BUILD_CACHE}" go test ./... -json -count=1 >"${JSON_REPORT}" 2>"${STDERR_REPORT}"
)
GO_TEST_EXIT_CODE=${PIPESTATUS[0]}
set -e

python3 "${ROOT_DIR}/scripts/ci/moderation_test_report.py" \
  --json-report "${JSON_REPORT}" \
  --stderr-report "${STDERR_REPORT}" \
  --go-test-exit-code "${GO_TEST_EXIT_CODE}"
