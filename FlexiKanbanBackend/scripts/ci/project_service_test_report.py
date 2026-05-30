#!/usr/bin/env python3
"""Generate project-service test summary for GitHub Actions."""

from __future__ import annotations

import argparse
import re

from go_test_summary import ReportConfig, humanize_identifier, run_report


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--json-report", required=True, help="Path to go test -json output")
    parser.add_argument("--stderr-report", default="", help="Path to go test stderr output")
    parser.add_argument("--go-test-exit-code", required=True, type=int, help="Exit code returned by go test")
    return parser.parse_args()


def classify_category(package: str, test_name: str) -> str:
    value = f"{package} {test_name}".lower()
    if "adapters/http" in value:
        if "safe" in value or "moderation" in value:
            return "http safe mode / moderation"
        if "jwt" in value or "auth" in value or "impersonation" in value:
            return "http authorization"
        if "chat" in value or "ws" in value:
            return "http chat tokens"
        return "http handlers"
    if "adapters/db" in value:
        return "database repositories"
    if "adapters/websocket" in value:
        return "websocket notifications"
    if "adapters/metrics" in value:
        return "metrics"
    if "/sync" in value or "usersync" in value:
        return "user synchronization"
    if "/moderation" in value:
        return "moderation persistence"
    if "invitation" in value:
        return "project invitations"
    if "template" in value:
        return "templates and recommendations"
    if "boardinternal" in value or "task" in value or "column" in value:
        return "boards support helpers"
    if "chat" in value:
        return "project chat integration"
    if "external" in value or "project" in value or "board" in value:
        return "projects and boards"
    return "other"


def describe_test(package: str, test_name: str) -> str:
    description = humanize_identifier(test_name)
    description = re.sub(r"\buse case\b", "use-case", description)
    if "adapters/http" in package:
        return f"проверка HTTP-обработчика: {description}"
    if "adapters/db" in package:
        return f"проверка репозитория БД: {description}"
    if "adapters/websocket" in package:
        return f"проверка websocket-событий: {description}"
    if "adapters/metrics" in package:
        return f"проверка метрик: {description}"
    if "/sync" in package:
        return f"проверка синхронизации пользователей: {description}"
    if "/moderation" in package:
        return f"проверка хранения результатов модерации: {description}"
    return f"проверка логики project-service: {description}"


def main() -> int:
    args = parse_args()
    return run_report(
        config=ReportConfig(
            title="Project-Service Test Report",
            service_label="Project-service",
            classify_category=classify_category,
            describe_test=describe_test,
        ),
        json_report=args.json_report,
        stderr_report=args.stderr_report,
        go_test_exit_code=args.go_test_exit_code,
    )


if __name__ == "__main__":
    raise SystemExit(main())
