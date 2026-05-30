#!/usr/bin/env python3
"""Shared GitHub Actions summary builder for Go test JSON reports."""

from __future__ import annotations

import json
import os
import re
import sys
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path
from typing import Callable


@dataclass
class TestResult:
    package: str
    name: str
    status: str = "unknown"
    output: list[str] = field(default_factory=list)


@dataclass
class PackageResult:
    name: str
    status: str = "unknown"
    output: list[str] = field(default_factory=list)


@dataclass
class ReportConfig:
    title: str
    service_label: str
    classify_category: Callable[[str, str], str]
    describe_test: Callable[[str, str], str]


@dataclass
class StructuredDetails:
    input_data: str
    output_data: str
    expected_result: str
    actual_result: str
    detail: str


def markdown_escape(value: str) -> str:
    return value.replace("|", "\\|").replace("\r", " ").replace("\n", " ")


def gha_escape(value: str) -> str:
    return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def humanize_identifier(value: str) -> str:
    source = value.split("/", 1)[-1]
    if source.startswith("Test"):
        source = source[4:]
    source = source.replace("_", " ")
    source = re.sub(r"([A-Z]{2,})([A-Z][a-z])", r"\1 \2", source)
    source = re.sub(r"([a-z0-9])([A-Z])", r"\1 \2", source)
    source = re.sub(r"\s+", " ", source).strip()
    source = source.lower()
    source = source.replace("ur ls", "urls")
    return source if source else "test case"


def load_results(report_path: Path) -> tuple[dict[str, TestResult], dict[str, PackageResult]]:
    test_results: dict[str, TestResult] = {}
    package_results: dict[str, PackageResult] = {}

    with report_path.open("r", encoding="utf-8") as handle:
        for raw_line in handle:
            line = raw_line.strip()
            if not line:
                continue
            try:
                event = json.loads(line)
            except json.JSONDecodeError:
                continue

            package = event.get("Package")
            action = event.get("Action")
            if not package or not action:
                continue

            package_record = package_results.setdefault(package, PackageResult(name=package))
            output = event.get("Output", "")
            if output:
                package_record.output.append(output.rstrip("\n"))

            test_name = event.get("Test")
            if test_name:
                key = f"{package}::{test_name}"
                test_record = test_results.setdefault(key, TestResult(package=package, name=test_name))
                if output:
                    test_record.output.append(output.rstrip("\n"))
                if action in ("pass", "fail", "skip"):
                    test_record.status = action
            elif action in ("pass", "fail", "skip"):
                package_record.status = action

    return test_results, package_results


def pick_leaf_tests(results: dict[str, TestResult]) -> list[TestResult]:
    tests = list(results.values())
    names_by_package: dict[str, set[str]] = defaultdict(set)
    for item in tests:
        names_by_package[item.package].add(item.name)

    leaf: list[TestResult] = []
    for item in tests:
        prefix = f"{item.name}/"
        if not any(name.startswith(prefix) for name in names_by_package[item.package]):
            leaf.append(item)

    return leaf


def clean_output_lines(lines: list[str]) -> list[str]:
    cleaned: list[str] = []
    for line in lines:
        text = line.strip()
        if not text:
            continue
        if text.startswith(("=== RUN", "--- PASS", "--- FAIL", "--- SKIP", "PASS", "FAIL")):
            continue
        if text.startswith("?   "):
            continue
        cleaned.append(text)
    return cleaned


def extract_failure_detail(lines: list[str]) -> str:
    cleaned = clean_output_lines(lines)
    detail_candidates = [
        line
        for line in cleaned
        if any(token in line.lower() for token in ("input", "output", "expected", "actual", "want", "got"))
    ]
    if detail_candidates:
        return " ; ".join(detail_candidates[-4:])
    if cleaned:
        return cleaned[-1]
    return "no failure output captured"


def load_stderr_lines(stderr_report: str) -> list[str]:
    if not stderr_report:
        return []
    path = Path(stderr_report)
    if not path.exists():
        return []
    with path.open("r", encoding="utf-8", errors="replace") as handle:
        return [line.rstrip("\n") for line in handle]


def is_noise_stderr(line: str) -> bool:
    text = line.strip()
    if not text:
        return True
    return text.startswith("go: downloading ")


def is_generic_package_detail(detail: str, package_name: str) -> bool:
    if not detail or detail == "no failure output captured":
        return True
    if detail.startswith("FAIL\t" + package_name):
        return True
    if detail.startswith("?   \t" + package_name):
        return True
    if detail.startswith("FAIL\t") and ("[setup failed]" in detail or "[build failed]" in detail):
        return True
    return False


def extract_stderr_detail(stderr_lines: list[str], package_name: str) -> str:
    if not stderr_lines:
        return ""

    package_marker = "# " + package_name
    for index, line in enumerate(stderr_lines):
        if line.strip() != package_marker:
            continue
        details: list[str] = []
        for follow in stderr_lines[index + 1 :]:
            stripped = follow.strip()
            if stripped.startswith("# ") and stripped != package_marker:
                break
            if not is_noise_stderr(follow):
                details.append(stripped)
        if details:
            for candidate in reversed(details):
                if not is_generic_package_detail(candidate, package_name):
                    return candidate
            return details[-1]

    candidates = [line.strip() for line in stderr_lines if package_name in line and not is_noise_stderr(line)]
    if candidates:
        for candidate in reversed(candidates):
            if not is_generic_package_detail(candidate, package_name):
                return candidate
        return candidates[-1]

    non_noise = [line.strip() for line in stderr_lines if not is_noise_stderr(line)]
    if non_noise:
        for candidate in reversed(non_noise):
            if not is_generic_package_detail(candidate, package_name):
                return candidate
        return non_noise[-1]
    return ""


def extract_named_values(lines: list[str], names: tuple[str, ...]) -> str:
    values: list[str] = []
    pattern = re.compile(
        r"(?P<key>" + "|".join(re.escape(name) for name in names) + r")(?:[._-][A-Za-z0-9_-]+)?=(?P<value>[^;,\n]+)",
        re.IGNORECASE,
    )
    for line in lines:
        for match in pattern.finditer(line):
            key = match.group("key")
            value = match.group("value").strip()
            values.append(f"{key}={value}")
    return "; ".join(values[-3:])


def build_structured_details(item: TestResult, description: str) -> StructuredDetails:
    cleaned = clean_output_lines(item.output)
    detail = extract_failure_detail(item.output)

    input_data = extract_named_values(cleaned, ("input", "inputs"))
    output_data = extract_named_values(cleaned, ("output", "outputs", "result", "response"))
    expected_result = extract_named_values(cleaned, ("expected", "want", "wants"))
    actual_result = extract_named_values(cleaned, ("actual", "got"))

    if not input_data:
        input_data = f"сценарий: {description}"
    if not output_data:
        output_data = "результат проверяемой функции или обработчика"
    if not expected_result:
        if item.status == "skip":
            expected_result = "тест может быть пропущен по условию"
        else:
            expected_result = "проверки теста должны выполниться успешно"
    if not actual_result:
        if item.status == "pass":
            actual_result = "совпало с ожидаемым результатом"
        elif item.status == "skip":
            actual_result = "тест пропущен"
        elif item.status == "fail":
            actual_result = detail
        else:
            actual_result = "результат не определен"

    return StructuredDetails(
        input_data=input_data,
        output_data=output_data,
        expected_result=expected_result,
        actual_result=actual_result,
        detail=detail,
    )


def build_package_detail(pkg: PackageResult, stderr_lines: list[str]) -> str:
    detail = extract_failure_detail(pkg.output)
    if is_generic_package_detail(detail, pkg.name):
        stderr_detail = extract_stderr_detail(stderr_lines, pkg.name)
        if stderr_detail:
            detail = stderr_detail
    return detail


def build_summary(
    config: ReportConfig,
    leaf_results: list[TestResult],
    package_results: dict[str, PackageResult],
    stderr_lines: list[str],
) -> tuple[str, int, int, list[dict[str, str]]]:
    leaf_results = sorted(
        leaf_results,
        key=lambda item: (config.classify_category(item.package, item.name), item.package, item.name),
    )
    overall = {"total": 0, "pass": 0, "fail": 0, "skip": 0, "unknown": 0}
    by_category: dict[str, dict[str, int]] = defaultdict(
        lambda: {"total": 0, "pass": 0, "fail": 0, "skip": 0, "unknown": 0}
    )
    failures: list[TestResult] = []

    for item in leaf_results:
        status = item.status if item.status in ("pass", "fail", "skip") else "unknown"
        category = config.classify_category(item.package, item.name)

        overall["total"] += 1
        overall[status] += 1
        by_category[category]["total"] += 1
        by_category[category][status] += 1

        if status == "fail":
            failures.append(item)

    package_failures = [
        {"name": pkg.name, "detail": build_package_detail(pkg, stderr_lines)}
        for pkg in package_results.values()
        if pkg.status == "fail"
    ]

    lines: list[str] = []
    lines.append(f"## {config.title}")
    lines.append("")
    lines.append(
        f"Overall: total={overall['total']}, pass={overall['pass']}, fail={overall['fail']}, "
        f"skip={overall['skip']}, unknown={overall['unknown']}"
    )
    lines.append("")
    lines.append("### Итоги по категориям")
    lines.append("")
    lines.append("| Категория | Всего | Пройдено | Провалено | Пропущено | Неизвестно |")
    lines.append("|---|---:|---:|---:|---:|---:|")
    if by_category:
        for category in sorted(by_category):
            row = by_category[category]
            lines.append(
                f"| {markdown_escape(category)} | {row['total']} | {row['pass']} | "
                f"{row['fail']} | {row['skip']} | {row['unknown']} |"
            )
    else:
        lines.append("| none | 0 | 0 | 0 | 0 | 0 |")

    lines.append("")
    lines.append("### Матрица тестов")
    lines.append("")
    lines.append(
        "| Тест | Что проверяется | Категория | Входные данные | Выходные данные | "
        "Ожидаемый результат | Реальный результат | Статус |"
    )
    lines.append("|---|---|---|---|---|---|---|---|")
    if leaf_results:
        for item in leaf_results:
            description = config.describe_test(item.package, item.name)
            details = build_structured_details(item, description)
            lines.append(
                f"| `{markdown_escape(item.name)}` | {markdown_escape(description)} | "
                f"{markdown_escape(config.classify_category(item.package, item.name))} | "
                f"{markdown_escape(details.input_data)} | {markdown_escape(details.output_data)} | "
                f"{markdown_escape(details.expected_result)} | {markdown_escape(details.actual_result)} | "
                f"{item.status.upper()} |"
            )
    else:
        lines.append("| no tests discovered | n/a | n/a | n/a | n/a | n/a | n/a | UNKNOWN |")

    if failures:
        lines.append("")
        lines.append("### Проваленные тесты")
        lines.append("")
        lines.append(
            "| Тест | Входные данные | Выходные данные | Ожидаемый результат | Реальный результат |"
        )
        lines.append("|---|---|---|---|---|")
        for item in failures:
            description = config.describe_test(item.package, item.name)
            details = build_structured_details(item, description)
            lines.append(
                f"| `{markdown_escape(item.name)}` | {markdown_escape(details.input_data)} | "
                f"{markdown_escape(details.output_data)} | {markdown_escape(details.expected_result)} | "
                f"{markdown_escape(details.actual_result)} |"
            )

    if package_failures:
        lines.append("")
        lines.append("### Ошибки пакетов")
        lines.append("")
        lines.append(
            "| Пакет | Входные данные | Выходные данные | Ожидаемый результат | Реальный результат |"
        )
        lines.append("|---|---|---|---|---|")
        for pkg in sorted(package_failures, key=lambda value: value["name"]):
            lines.append(
                f"| `{markdown_escape(pkg['name'])}` | пакет Go-тестов | сборка и запуск пакета | "
                f"пакет должен собраться, а тесты должны пройти | {markdown_escape(pkg['detail'])} |"
            )

    return "\n".join(lines) + "\n", len(failures), len(package_failures), package_failures


def emit_failure_annotations(
    service_label: str,
    leaf_results: list[TestResult],
    package_failures: list[dict[str, str]],
) -> None:
    for item in leaf_results:
        if item.status != "fail":
            continue
        detail = extract_failure_detail(item.output)
        message = f"{item.package}::{item.name}: {detail}"
        print(f"::error title={service_label} test failed::{gha_escape(message)}")

    for pkg in sorted(package_failures, key=lambda value: value["name"]):
        message = f"{pkg['name']}: {pkg['detail']}"
        print(f"::error title={service_label} package failure::{gha_escape(message)}")


def write_step_summary(summary: str) -> None:
    target = os.getenv("GITHUB_STEP_SUMMARY")
    if not target:
        return
    with Path(target).open("a", encoding="utf-8") as handle:
        handle.write(summary)


def append_preflight_failure(summary: str, stderr_lines: list[str]) -> tuple[str, list[dict[str, str]]]:
    candidates = [line.strip() for line in stderr_lines if not is_noise_stderr(line)]
    detail = candidates[-1] if candidates else "go test failed before JSON report generation"
    package_failures = [{"name": "go test", "detail": detail}]
    lines = [summary.rstrip("\n"), "", "### Ошибки пакетов", ""]
    lines.append(
        "| Пакет | Входные данные | Выходные данные | Ожидаемый результат | Реальный результат |"
    )
    lines.append("|---|---|---|---|---|")
    lines.append(
        f"| `go test` | команда запуска тестов | JSON-отчет Go-тестов | "
        f"тесты должны запуститься и отдать события отчета | {markdown_escape(detail)} |"
    )
    return "\n".join(lines) + "\n", package_failures


def run_report(
    *,
    config: ReportConfig,
    json_report: str,
    go_test_exit_code: int,
    stderr_report: str = "",
) -> int:
    report_path = Path(json_report)
    if not report_path.exists():
        print(f"JSON report file does not exist: {report_path}", file=sys.stderr)
        return 2

    test_results, package_results = load_results(report_path)
    leaf_results = pick_leaf_tests(test_results)
    stderr_lines = load_stderr_lines(stderr_report)
    summary, failed_tests_count, package_failures_count, package_failures = build_summary(
        config,
        leaf_results,
        package_results,
        stderr_lines,
    )
    if go_test_exit_code != 0 and failed_tests_count == 0 and package_failures_count == 0:
        summary, package_failures = append_preflight_failure(summary, stderr_lines)
        package_failures_count = len(package_failures)

    print(summary)
    write_step_summary(summary)
    emit_failure_annotations(config.service_label, leaf_results, package_failures)

    if go_test_exit_code != 0 or failed_tests_count != 0 or package_failures_count != 0:
        print(
            f"{config.service_label} tests failed: go_test_exit_code={go_test_exit_code}, "
            f"failed_tests={failed_tests_count}, package_failures={package_failures_count}",
            file=sys.stderr,
        )
        return 1

    return 0
