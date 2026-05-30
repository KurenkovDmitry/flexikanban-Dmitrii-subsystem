#!/usr/bin/env python3
"""Generate email-sender test summary for GitHub Actions."""

from __future__ import annotations

import argparse
import os
import re
import sys
import xml.etree.ElementTree as et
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
    duration: float = 0.0


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser()
    parser.add_argument("--reports-dir", required=True, help="Path to surefire reports directory")
    parser.add_argument("--maven-log", required=True, help="Path to Maven test output log")
    parser.add_argument("--maven-exit-code", required=True, type=int, help="Exit code returned by mvnw test")
    return parser.parse_args()


def markdown_escape(value: str) -> str:
    return value.replace("|", "\\|").replace("\n", " ")


def gha_escape(value: str) -> str:
    return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def classify_category(classname: str) -> str:
    value = classname.lower()
    if ".service." in value:
        return "service logic"
    if "emailkafkaconsumer" in value:
        return "kafka consumer"
    if ".configs." in value and "kafkaconsumerconfig" in value:
        return "kafka config"
    if ".configs." in value and "kafkaexecutorconfig" in value:
        return "kafka config"
    if ".configs." in value and "securityconfig" in value:
        return "security"
    if "metricsconfig" in value:
        return "metrics/config"
    if "applicationtests" in value:
        return "smoke"
    return "other"


def describe_test(classname: str, test_name: str) -> str:
    source = trf.humanize_identifier(test_name)
    if source:
        return source
    fallback = classname.rsplit(".", maxsplit=1)[-1].replace("Test", "")
    return trf.humanize_identifier(fallback) if fallback else "test case"


def extract_failure_detail(raw: str) -> str:
    if not raw:
        return "no failure output captured"

    lines = [line.strip() for line in raw.splitlines() if line.strip()]
    candidates = [line for line in lines if any(key in line.lower() for key in ("input=", "expected", "actual"))]
    if candidates:
        return " ; ".join(candidates[-3:])
    if lines:
        return lines[-1]
    return "no failure output captured"


def parse_surefire_reports(reports_dir: Path) -> list[TestCaseResult]:
    results: list[TestCaseResult] = []
    for xml_file in sorted(reports_dir.glob("TEST-*.xml")):
        try:
            root = et.parse(xml_file).getroot()
        except et.ParseError:
            continue

        for case in root.findall("testcase"):
            classname = case.attrib.get("classname", "")
            name = case.attrib.get("name", "")
            duration_raw = case.attrib.get("time", "0")
            try:
                duration = float(duration_raw)
            except ValueError:
                duration = 0.0

            skipped = case.find("skipped")
            failure = case.find("failure")
            error = case.find("error")

            if skipped is not None:
                status = "skip"
                detail = skipped.attrib.get("message", "") or (skipped.text or "")
            elif failure is not None:
                status = "fail"
                detail = (failure.attrib.get("message", "") + "\n" + (failure.text or "")).strip()
            elif error is not None:
                status = "error"
                detail = (error.attrib.get("message", "") + "\n" + (error.text or "")).strip()
            else:
                status = "pass"
                detail = ""

            results.append(
                TestCaseResult(
                    classname=classname,
                    name=name,
                    status=status,
                    detail=trf.extract_failure_detail(detail),
                    duration=duration,
                )
            )
    return results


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
    lines.append("## Email-Sender Test Report")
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
            description = describe_test(item.classname, item.name)
            details = trf.build_structured_details(
                description=description,
                status=item.status,
                detail=item.detail,
                output_label="результат обработки email-sender",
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
            description = describe_test(item.classname, item.name)
            details = trf.build_structured_details(
                description=description,
                status=item.status,
                detail=item.detail,
                output_label="результат обработки email-sender",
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
        print(f"::error title=Email-sender test failed::{gha_escape(message)}")


def write_step_summary(summary: str) -> None:
    target = os.getenv("GITHUB_STEP_SUMMARY")
    if not target:
        return
    with Path(target).open("a", encoding="utf-8") as handle:
        handle.write(summary)


def tail_maven_log(log_path: Path, limit: int = 60) -> str:
    if not log_path.exists():
        return "Maven log is unavailable."
    lines = log_path.read_text(encoding="utf-8", errors="ignore").splitlines()
    return "\n".join(lines[-limit:])


def main() -> int:
    args = parse_args()
    reports_dir = Path(args.reports_dir)
    maven_log_path = Path(args.maven_log)

    results = parse_surefire_reports(reports_dir) if reports_dir.exists() else []
    summary, failed = build_summary(results)

    print(summary)
    write_step_summary(summary)
    emit_failure_annotations(failed)

    if args.maven_exit_code != 0 or failed:
        if not results:
            tail = tail_maven_log(maven_log_path)
            print(
                "email-sender tests failed before report generation or no XML report found.\n"
                "Last Maven output:\n"
                f"{tail}",
                file=sys.stderr,
            )
        print(
            f"email-sender tests failed: maven_exit_code={args.maven_exit_code}, failed_tests={len(failed)}",
            file=sys.stderr,
        )
        return 1

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
