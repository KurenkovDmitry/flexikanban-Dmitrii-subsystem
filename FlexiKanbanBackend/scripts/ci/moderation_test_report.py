#!/usr/bin/env python3
"""Generate moderation-service test summary for GitHub Actions."""

from __future__ import annotations

import argparse

from go_test_summary import ReportConfig, humanize_identifier, run_report


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--json-report", required=True, help="Path to go test -json output")
    parser.add_argument("--stderr-report", default="", help="Path to go test stderr output")
    parser.add_argument("--go-test-exit-code", required=True, type=int, help="Exit code returned by go test")
    return parser.parse_args()


def classify_category(package: str, test_name: str) -> str:
    value = f"{package} {test_name}".lower()
    if any(token in value for token in ("textmoderation", "moderatetext", "reporttext", "term")):
        return "text moderation"
    if any(token in value for token in ("filemoderation", "moderatefile", "image", "dhash")):
        return "file moderation"
    if any(token in value for token in ("pipeline", "eod", "recheck")):
        return "pipeline/recheck"
    if "repository" in value or "mongo" in value:
        return "moderation storage"
    if "kafka" in value or "publisher" in value or "consumer" in value:
        return "message exchange"
    return "other"


def describe_test(package: str, test_name: str) -> str:
    return f"проверка логики moderation-service: {humanize_identifier(test_name)}"


def main() -> int:
    args = parse_args()
    return run_report(
        config=ReportConfig(
            title="Moderation-Service Test Report",
            service_label="Moderation-service",
            classify_category=classify_category,
            describe_test=describe_test,
        ),
        json_report=args.json_report,
        stderr_report=args.stderr_report,
        go_test_exit_code=args.go_test_exit_code,
    )


if __name__ == "__main__":
    raise SystemExit(main())
