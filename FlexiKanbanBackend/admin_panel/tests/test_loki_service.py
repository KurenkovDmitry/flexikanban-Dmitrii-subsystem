"""Tests for Loki query helper service."""

from __future__ import annotations

import importlib.util
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

MODULE_PATH = Path(__file__).resolve().parents[1] / "services" / "loki_service.py"
SPEC = importlib.util.spec_from_file_location("admin_panel_services_loki_service", MODULE_PATH)
assert SPEC and SPEC.loader
loki_service = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = loki_service
SPEC.loader.exec_module(loki_service)


class _FakeResponse:
    def __init__(self, status_code: int, payload: dict | None = None, text: str = "") -> None:
        self.status_code = status_code
        self._payload = payload
        self.text = text

    def json(self) -> dict:
        if self._payload is None:
            raise ValueError("invalid json")
        return self._payload


class LokiServiceTestCase(unittest.TestCase):
    def test_escape_logql_string(self) -> None:
        value = 'chat"service\\x'
        escaped = loki_service._escape_logql_string(value)
        self.assertEqual(escaped, 'chat\\"service\\\\x')

    def test_escape_logql_regex_fragment(self) -> None:
        escaped = loki_service._escape_logql_regex_fragment("chat-service")
        self.assertEqual(escaped, "chat\\\\-service")

    @patch.object(loki_service.requests, "get")
    def test_query_range_parses_stream_rows(self, get_mock) -> None:
        get_mock.return_value = _FakeResponse(
            200,
            payload={
                "status": "success",
                "data": {
                    "result": [
                        {"values": [["1000", "line-a"], ["2000", "line-b"]]},
                        {"values": [["bad", "skip"]]},
                    ]
                },
            },
        )

        rows = loki_service._query_range("http://loki:3100", '{app="svc"}', 1, 2, 10)
        self.assertEqual(rows, [(1000, "line-a"), (2000, "line-b")])

    @patch.object(loki_service.requests, "get")
    def test_query_range_raises_on_non_200(self, get_mock) -> None:
        get_mock.return_value = _FakeResponse(400, payload={"status": "error"}, text="parse error")

        with self.assertRaises(loki_service.LokiQueryError) as ctx:
            loki_service._query_range("http://loki:3100", '{app="svc"}', 1, 2, 10)

        self.assertIn("HTTP 400", str(ctx.exception))

    @patch.object(loki_service, "_query_range")
    def test_fetch_logs_returns_no_logs_message_when_empty(self, query_mock) -> None:
        query_mock.return_value = []

        output = loki_service.fetch_logs("http://loki:3100", "chat-service", limit=50, window_minutes=5)
        self.assertIn("Нет логов в Loki", output)

    @patch.object(loki_service, "_query_range")
    def test_fetch_logs_deduplicates_and_sorts(self, query_mock) -> None:
        query_mock.side_effect = [
            [(3_000_000_000, "third"), (1_000_000_000, "first")],
            [(1_000_000_000, "first"), (2_000_000_000, "second")],
            [],
        ]

        output = loki_service.fetch_logs("http://loki:3100", "chat-service", limit=10, window_minutes=5)
        lines = [line for line in output.splitlines() if line.strip()]
        self.assertEqual(len(lines), 3)
        self.assertTrue(lines[0].endswith("first"))
        self.assertTrue(lines[1].endswith("second"))
        self.assertTrue(lines[2].endswith("third"))

    @patch.object(loki_service, "_query_range")
    def test_fetch_logs_uses_bounded_container_name_fallback(self, query_mock) -> None:
        query_mock.return_value = []

        loki_service.fetch_logs("http://loki:3100", "notification-service", limit=10, window_minutes=5)

        queries = [call.args[1] for call in query_mock.call_args_list]
        self.assertIn('{app="notification-service"}', queries)
        self.assertIn('{compose_service="notification-service"}', queries)
        self.assertIn('{container=~"(^|.*[-_])notification\\\\-service[-_][0-9]+$"}', queries)
        self.assertFalse(any('.*notification\\\\-service.*' in query for query in queries))

    def test_fetch_logs_rejects_missing_inputs(self) -> None:
        with self.assertRaises(loki_service.LokiQueryError):
            loki_service.fetch_logs("", "chat-service")
        with self.assertRaises(loki_service.LokiQueryError):
            loki_service.fetch_logs("http://loki:3100", "")


if __name__ == "__main__":
    unittest.main(verbosity=2)
