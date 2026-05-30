#!/usr/bin/env python3
"""Shared formatting helpers for CI test summaries."""

from __future__ import annotations

import re
from dataclasses import dataclass


@dataclass
class StructuredDetails:
    input_data: str
    output_data: str
    expected_result: str
    actual_result: str


def markdown_escape(value: str) -> str:
    return value.replace("|", "\\|").replace("\r", " ").replace("\n", " ")


def gha_escape(value: str) -> str:
    return value.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")


def humanize_identifier(value: str) -> str:
    source = value.replace("_", " ")
    source = re.sub(r"([A-Z]{2,})([A-Z][a-z])", r"\1 \2", source)
    source = re.sub(r"([a-z0-9])([A-Z])", r"\1 \2", source)
    source = re.sub(r"\s+", " ", source).strip()
    source = source.lower()
    source = source.replace("ur ls", "urls")
    return source if source else "test case"


def extract_failure_detail(raw: str) -> str:
    if not raw:
        return "no failure output captured"

    lines = [line.strip() for line in raw.splitlines() if line.strip()]
    candidates = [
        line
        for line in lines
        if any(token in line.lower() for token in ("input", "output", "expected", "actual", "want", "got", "assert"))
    ]
    if candidates:
        return " ; ".join(candidates[-4:])
    if lines:
        return lines[-1]
    return "no failure output captured"


def extract_named_values(lines: list[str], names: tuple[str, ...]) -> str:
    values: list[str] = []
    pattern = re.compile(
        r"(?P<key>" + "|".join(re.escape(name) for name in names) + r")(?:[._-][A-Za-z0-9_-]+)?=(?P<value>[^;,\n]+)",
        re.IGNORECASE,
    )
    for line in lines:
        for match in pattern.finditer(line):
            values.append(f"{match.group('key')}={match.group('value').strip()}")
    return "; ".join(values[-3:])


def build_structured_details(
    *,
    description: str,
    status: str,
    detail: str = "",
    output_label: str = "результат проверяемого теста",
) -> StructuredDetails:
    lines = [line.strip() for line in detail.splitlines() if line.strip()]
    if not lines and detail:
        lines = [detail.strip()]

    input_data = extract_named_values(lines, ("input", "inputs", "given", "when"))
    output_data = extract_named_values(lines, ("output", "outputs", "result", "response"))
    expected_result = extract_named_values(lines, ("expected", "expect", "want", "wants"))
    actual_result = extract_named_values(lines, ("actual", "got"))

    normalized_status = status.lower()
    normalized_detail = detail.strip() or "no failure output captured"

    if not input_data:
        input_data = f"сценарий: {description}"
    if not output_data:
        output_data = output_label
    if not expected_result:
        if normalized_status == "skip":
            expected_result = "тест может быть пропущен по условию"
        else:
            expected_result = "проверки теста должны выполниться успешно"
    if not actual_result:
        if normalized_status == "pass":
            actual_result = "совпало с ожидаемым результатом"
        elif normalized_status == "skip":
            actual_result = "тест пропущен"
        elif normalized_status in ("fail", "error"):
            actual_result = normalized_detail
        else:
            actual_result = "результат не определен"

    return StructuredDetails(
        input_data=input_data,
        output_data=output_data,
        expected_result=expected_result,
        actual_result=actual_result,
    )


def test_matrix_header() -> list[str]:
    return [
        "| Тест | Что проверяется | Категория | Входные данные | Выходные данные | Ожидаемый результат | Реальный результат | Статус |",
        "|---|---|---|---|---|---|---|---|",
    ]


def failed_tests_header() -> list[str]:
    return [
        "| Тест | Входные данные | Выходные данные | Ожидаемый результат | Реальный результат |",
        "|---|---|---|---|---|",
    ]
