#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REPORT_DIR="${RUNNER_TEMP:-/tmp}/admin-panel-ci"
UNITTEST_LOG="${REPORT_DIR}/unittest.log"

mkdir -p "${REPORT_DIR}"
: > "${UNITTEST_LOG}"

set +e
(
  cd "${ROOT_DIR}"
  python3 -m unittest discover -s admin_panel/tests -p 'test_*.py' -v
) 2>&1 | tee "${UNITTEST_LOG}"
UNITTEST_EXIT_CODE=${PIPESTATUS[0]}
set -e

python3 "${ROOT_DIR}/scripts/ci/admin_panel_test_report.py" \
  --unittest-log "${UNITTEST_LOG}" \
  --unittest-exit-code "${UNITTEST_EXIT_CODE}"
