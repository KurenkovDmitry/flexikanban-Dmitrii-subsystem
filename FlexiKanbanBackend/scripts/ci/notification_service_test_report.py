#!/usr/bin/env python3
"""Generate notification-service unittest summary for GitHub Actions."""

from __future__ import annotations

import argparse
import os
import re
import sys
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path

import test_report_format as trf


@dataclass
class TestCaseResult:
    classname: str
    name: str
    status: str
    detail: str = ""


RESULT_LINE_RE = re.compile(
    r"^(?P<name>\S+)\s+\((?P<classname>[^)]+)\)\s+\.\.\.\s+"
    r"(?P<status>ok|FAIL|ERROR|skipped(?:\s+'.*')?)$"
)
FAILURE_HEADER_RE = re.compile(r"^(FAIL|ERROR):\s+(?P<name>\S+)\s+\((?P<classname>[^)]+)\)$")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--unittest-log", required=True, help="Path to unittest verbose output log")
    parser.add_argument("--unittest-exit-code", required=True, type=int, help="Exit code returned by unittest")
    return parser.parse_args()


def markdown_escape(value: str) -> str:
    return value.replace("|", "\\|").replace("\n", " ")


def gha_escape(value: str) -> str:
    return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def classify_category(classname: str) -> str:
    value = classname.lower()
    if "config" in value:
        return "config"
    if "template" in value or "renderer" in value:
        return "templates"
    if "scheduler" in value:
        return "scheduler"
    if "model" in value:
        return "models/validation"
    if "api" in value:
        return "api"
    return "other"


def describe_test(test_name: str) -> str:
    source = test_name.replace("_", " ").strip()
    if source.startswith("test "):
        source = source[5:]
    if source.startswith("test_"):
        source = source[5:]
    return trf.humanize_identifier(source) if source else "test case"


def extract_failure_detail(raw: str) -> str:
    if raw == "":
        return "no failure output captured"

    lines = [line.strip() for line in raw.splitlines() if line.strip() != ""]
    if not lines:
        return "no failure output captured"

    assertion_like = [line for line in lines if "assert" in line.lower() or "error" in line.lower()]
    if assertion_like:
        return assertion_like[-1]
    return lines[-1]


def parse_unittest_log(log_path: Path) -> list[TestCaseResult]:
    if not log_path.exists():
        return []

    lines = log_path.read_text(encoding="utf-8", errors="ignore").splitlines()
    failure_details = parse_failure_details(lines)
    results: list[TestCaseResult] = []

    for line in lines:
        match = RESULT_LINE_RE.match(line.strip())
        if not match:
            continue

        status_raw = match.group("status")
        if status_raw == "ok":
            status = "pass"
        elif status_raw.startswith("skipped"):
            status = "skip"
        elif status_raw == "FAIL":
            status = "fail"
        else:
            status = "error"

        classname = match.group("classname")
        name = match.group("name")
        full_name = f"{classname}#{name}"
        detail = failure_details.get(full_name, "")
        results.append(TestCaseResult(classname=classname, name=name, status=status, detail=trf.extract_failure_detail(detail)))

    return results


def parse_failure_details(lines: list[str]) -> dict[str, str]:
    details: dict[str, str] = {}
    i = 0
    while i < len(lines):
        match = FAILURE_HEADER_RE.match(lines[i].strip())
        if not match:
            i += 1
            continue

        classname = match.group("classname")
        name = match.group("name")
        full_name = f"{classname}#{name}"
        buffer: list[str] = []

        i += 1
        while i < len(lines):
            current = lines[i]
            if FAILURE_HEADER_RE.match(current.strip()):
                break
            if current.startswith("Ran ") or current.startswith("FAILED ") or current.startswith("OK"):
                break
            buffer.append(current)
            i += 1

        details[full_name] = "\n".join(buffer).strip()

    return details


def build_summary(results: list[TestCaseResult]) -> tuple[str, list[TestCaseResult]]:
    sorted_results = sorted(results, key=lambda item: (classify_category(item.classname), item.classname, item.name))
    overall = {"total": 0, "pass": 0, "fail": 0, "error": 0, "skip": 0}
    by_category: dict[str, dict[str, int]] = defaultdict(lambda: {"total": 0, "pass": 0, "fail": 0, "error": 0, "skip": 0})
    failed: list[TestCaseResult] = []

    for item in sorted_results:
        overall["total"] += 1
        overall[item.status] += 1

        category = classify_category(item.classname)
        by_category[category]["total"] += 1
        by_category[category][item.status] += 1

        if item.status in ("fail", "error"):
            failed.append(item)

    lines: list[str] = []
    lines.append("## Notification-Service Test Report")
    lines.append("")
    lines.append(
        f"Overall: total={overall['total']}, pass={overall['pass']}, fail={overall['fail']}, "
        f"error={overall['error']}, skip={overall['skip']}"
    )
    lines.append("")
    lines.append("### Category Totals")
    lines.append("")
    lines.append("| Category | Total | Pass | Fail | Error | Skip |")
    lines.append("|---|---:|---:|---:|---:|---:|")
    if by_category:
        for category in sorted(by_category):
            row = by_category[category]
            lines.append(
                f"| {markdown_escape(category)} | {row['total']} | {row['pass']} | {row['fail']} | {row['error']} | {row['skip']} |"
            )
    else:
        lines.append("| none | 0 | 0 | 0 | 0 | 0 |")

    lines.append("")
    lines.append("### Test Matrix")
    lines.append("")
    lines.extend(trf.test_matrix_header())
    if sorted_results:
        for item in sorted_results:
            full_name = f"{item.classname}#{item.name}" if item.classname else item.name
            description = describe_test(item.name)
            details = trf.build_structured_details(
                description=description,
                status=item.status,
                detail=item.detail,
                output_label="результат проверки notification-service",
            )
            lines.append(
                f"| `{markdown_escape(full_name)}` | {markdown_escape(description)} | "
                f"{markdown_escape(classify_category(item.classname))} | "
                f"{markdown_escape(details.input_data)} | {markdown_escape(details.output_data)} | "
                f"{markdown_escape(details.expected_result)} | {markdown_escape(details.actual_result)} | "
                f"{item.status.upper()} |"
            )
    else:
        lines.append("| no tests discovered | n/a | n/a | n/a | n/a | n/a | n/a | UNKNOWN |")

    if failed:
        lines.append("")
        lines.append("### Failed Tests")
        lines.append("")
        lines.extend(trf.failed_tests_header())
        for item in failed:
            full_name = f"{item.classname}#{item.name}" if item.classname else item.name
            description = describe_test(item.name)
            details = trf.build_structured_details(
                description=description,
                status=item.status,
                detail=item.detail,
                output_label="результат проверки notification-service",
            )
            lines.append(
                f"| `{markdown_escape(full_name)}` | {markdown_escape(details.input_data)} | "
                f"{markdown_escape(details.output_data)} | {markdown_escape(details.expected_result)} | "
                f"{markdown_escape(details.actual_result)} |"
            )

    return "\n".join(lines) + "\n", failed


def emit_failure_annotations(failed: list[TestCaseResult]) -> None:
    for item in failed:
        full_name = f"{item.classname}#{item.name}" if item.classname else item.name
        message = f"{full_name} -> {item.detail}"
        print(f"::error title=Notification-service test failed::{gha_escape(message)}")


def write_step_summary(summary: str) -> None:
    target = os.getenv("GITHUB_STEP_SUMMARY")
    if not target:
        return
    with Path(target).open("a", encoding="utf-8") as handle:
        handle.write(summary)


def tail_unittest_log(log_path: Path, limit: int = 80) -> str:
    if not log_path.exists():
        return "Unittest log is unavailable."
    lines = log_path.read_text(encoding="utf-8", errors="ignore").splitlines()
    return "\n".join(lines[-limit:])


def main() -> int:
    args = parse_args()
    log_path = Path(args.unittest_log)

    results = parse_unittest_log(log_path)
    summary, failed = build_summary(results)

    print(summary)
    write_step_summary(summary)
    emit_failure_annotations(failed)

    if args.unittest_exit_code != 0 or failed:
        if not results:
            tail = tail_unittest_log(log_path)
            print(
                "notification-service tests failed before report generation or no parsed tests found.\n"
                "Last unittest output:\n"
                f"{tail}",
                file=sys.stderr,
            )
        print(
            f"notification-service tests failed: unittest_exit_code={args.unittest_exit_code}, failed_tests={len(failed)}",
            file=sys.stderr,
        )
        return 1

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
