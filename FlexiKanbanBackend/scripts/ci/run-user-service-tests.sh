#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
REPORT_DIR="${RUNNER_TEMP:-/tmp}/user-service-ci"
REPORTS_PATH="${ROOT_DIR}/user-service/target/surefire-reports"
MAVEN_LOG="${REPORT_DIR}/maven-test.log"

mkdir -p "${REPORT_DIR}"
rm -rf "${REPORTS_PATH}"
: > "${MAVEN_LOG}"

set +e
(
  cd "${ROOT_DIR}/user-service"
  bash ./mvnw test -DskipITs -DtrimStackTrace=false
) | tee "${MAVEN_LOG}"
MAVEN_EXIT_CODE=${PIPESTATUS[0]}
set -e

python3 "${ROOT_DIR}/scripts/ci/user_service_test_report.py" \
  --reports-dir "${REPORTS_PATH}" \
  --maven-log "${MAVEN_LOG}" \
  --maven-exit-code "${MAVEN_EXIT_CODE}"
