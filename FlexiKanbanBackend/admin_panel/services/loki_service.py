"""Loki log query helpers."""

from __future__ import annotations

from datetime import datetime, timezone
import re
import time
from typing import List, Tuple

import requests


class LokiQueryError(RuntimeError):
    """Ошибка запроса или разбора ответа Loki."""


def _format_ts_ns(ts_ns: int) -> str:
    dt = datetime.fromtimestamp(ts_ns / 1_000_000_000, tz=timezone.utc)
    return dt.strftime("%Y-%m-%d %H:%M:%S")


def _query_range(base_url: str, query: str, start_ns: int, end_ns: int, limit: int) -> List[Tuple[int, str]]:
    """Выполнить один Loki query_range и вернуть строки (timestamp_ns, message)."""

    url = f"{base_url.rstrip('/')}/loki/api/v1/query_range"
    try:
        response = requests.get(
            url,
            params={
                "query": query,
                "start": str(start_ns),
                "end": str(end_ns),
                "limit": str(limit),
                "direction": "BACKWARD",
            },
            timeout=10,
        )
    except requests.RequestException as exc:
        raise LokiQueryError(f"не удалось обратиться к Loki: {exc}") from exc

    if response.status_code != 200:
        text = response.text.strip()
        raise LokiQueryError(f"Loki вернул HTTP {response.status_code}: {text[:300]}")

    try:
        payload = response.json()
    except ValueError as exc:
        raise LokiQueryError("Loki вернул невалидный JSON") from exc

    if payload.get("status") != "success":
        raise LokiQueryError(f"ошибка Loki: {payload}")

    result = payload.get("data", {}).get("result", [])
    if not isinstance(result, list):
        raise LokiQueryError("неожиданный формат ответа Loki")

    rows: List[Tuple[int, str]] = []
    for stream in result:
        values = stream.get("values", [])
        if not isinstance(values, list):
            continue
        for item in values:
            if not isinstance(item, list) or len(item) < 2:
                continue
            raw_ts, line = item[0], item[1]
            try:
                ts_ns = int(raw_ts)
            except (TypeError, ValueError):
                continue
            rows.append((ts_ns, str(line).rstrip()))
    return rows


def _escape_logql_string(value: str) -> str:
    """Escape string for LogQL quoted literals."""

    return value.replace("\\", "\\\\").replace('"', '\\"')


def _escape_logql_regex_fragment(value: str) -> str:
    """Escape regex fragment for LogQL quoted literals.

    LogQL parses escapes in quoted strings before handing pattern to regex engine,
    so every backslash from regex escaping must be doubled.
    """

    return re.escape(value).replace("\\", "\\\\")


def fetch_logs(base_url: str, app: str, limit: int = 300, window_minutes: int = 30) -> str:
    """Загрузить логи сервиса из Loki по app/compose_service/container labels."""

    if not base_url:
        raise LokiQueryError("LOKI_BASE_URL не задан")
    if not app:
        raise LokiQueryError("имя сервиса не задано")

    end_ns = time.time_ns()
    start_ns = end_ns - (window_minutes * 60 * 1_000_000_000)
    escaped_exact = _escape_logql_string(app)
    escaped_regex = _escape_logql_regex_fragment(app)
    container_name_regex = f"(^|.*[-_]){escaped_regex}[-_][0-9]+$"
    queries = [
        f'{{app="{escaped_exact}"}}',
        f'{{compose_service="{escaped_exact}"}}',
        f'{{container=~"{container_name_regex}"}}',
    ]

    rows: List[Tuple[int, str]] = []
    seen: set[Tuple[int, str]] = set()
    for query in queries:
        query_rows = _query_range(base_url, query, start_ns, end_ns, limit)
        for row in query_rows:
            if row in seen:
                continue
            seen.add(row)
            rows.append(row)

    if not rows:
        return f"Нет логов в Loki за последние {window_minutes} мин."

    rows.sort(key=lambda x: x[0])
    tail = rows[-limit:]
    formatted = [f"{_format_ts_ns(ts_ns)} {line}" for ts_ns, line in tail]
    return "\n".join(formatted)


__all__ = ["LokiQueryError", "fetch_logs"]
