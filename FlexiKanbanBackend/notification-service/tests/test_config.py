from __future__ import annotations

import os
import unittest
from unittest.mock import patch

from src.config import Settings, _env, _env_int, _parse_slots


class ConfigHelpersTestCase(unittest.TestCase):
    def test_env_uses_default_when_missing_or_blank(self) -> None:
        with patch.dict(os.environ, {}, clear=True):
            self.assertEqual(_env("MISSING_VALUE", "fallback"), "fallback")

        with patch.dict(os.environ, {"BLANK_VALUE": "   "}, clear=True):
            self.assertEqual(_env("BLANK_VALUE", "fallback"), "fallback")

    def test_env_strips_value(self) -> None:
        with patch.dict(os.environ, {"RAW_VALUE": "  ready  "}, clear=True):
            self.assertEqual(_env("RAW_VALUE", "fallback"), "ready")

    def test_env_int_applies_default_and_clamps(self) -> None:
        with patch.dict(os.environ, {"TEST_INT": "invalid"}, clear=True):
            self.assertEqual(_env_int("TEST_INT", 10, 1, 20), 10)

        with patch.dict(os.environ, {"TEST_INT": "-5"}, clear=True):
            self.assertEqual(_env_int("TEST_INT", 10, 1, 20), 1)

        with patch.dict(os.environ, {"TEST_INT": "99"}, clear=True):
            self.assertEqual(_env_int("TEST_INT", 10, 1, 20), 20)

        with patch.dict(os.environ, {"TEST_INT": "12"}, clear=True):
            self.assertEqual(_env_int("TEST_INT", 10, 1, 20), 12)

    def test_parse_slots_filters_invalid_and_deduplicates(self) -> None:
        parsed = _parse_slots("09,09:00,10:30,foo,24:00,11:75,12:15,10:30")
        self.assertEqual(parsed, [(9, 0), (10, 30), (12, 15)])

    def test_parse_slots_falls_back_to_default(self) -> None:
        parsed = _parse_slots(" , invalid , 77:10")
        self.assertEqual(parsed, [(hour, 0) for hour in range(9, 22)])

    def test_settings_from_env_reads_all_core_values(self) -> None:
        env = {
            "NOTIFICATION_HTTP_HOST": "127.0.0.1",
            "NOTIFICATION_HTTP_PORT": "70000",
            "POSTGRES_DSN": "postgres://example",
            "NOTIFICATION_USER_SERVICE_BASE_URL": "http://user-service.local:8080",
            "NOTIFICATION_USER_SERVICE_TIMEOUT_SECONDS": "0",
            "PROJECT_SERVICE_GRPC_TARGET": "project-service.local:9191",
            "PROJECT_SERVICE_INTERNAL_TOKEN": "token-value",
            "PROJECT_SERVICE_GRPC_BATCH_SIZE": "9000",
            "PROJECT_SERVICE_GRPC_TIMEOUT_SECONDS": "0",
            "NOTIFICATION_SCAN_INTERVAL_MINUTES": "0",
            "NOTIFICATION_SCAN_WINDOW_HOURS": "400",
            "NOTIFICATION_SCAN_PAST_HOURS": "8",
            "NOTIFICATION_DEFAULT_DELIVERY_HOUR": "25",
            "NOTIFICATION_DEFAULT_TIMEZONE": "Europe/Moscow",
            "NOTIFICATION_DELIVERY_SLOTS": "08:30,18",
            "FRONTEND_BASE_URL": "https://frontend.local",
            "NOTIFICATION_ADMIN_TOKEN": "admin-token",
            "NOTIFICATION_ADMIN_PANEL_SIGNING_SECRET": "admin-panel-secret",
            "KAFKA_EMAIL_TOPIC": "custom-topic",
            "KAFKA_EMAIL_BOOTSTRAP_SERVERS": "kafka.local:9092",
            "SCHEMA_REGISTRY_URL": "http://schema.local:8081",
            "NOTIFICATION_KAFKA_PRODUCER_RETRIES": "200",
            "NOTIFICATION_KAFKA_DELIVERY_TIMEOUT_MS": "900",
            "NOTIFICATION_KAFKA_REQUEST_TIMEOUT_MS": "500000",
            "NOTIFICATION_KAFKA_LINGER_MS": "10",
            "NOTIFICATION_KAFKA_BATCH_SIZE": "65536",
            "NOTIFICATION_KAFKA_MAX_REQUEST_SIZE": "99999999",
            "NOTIFICATION_KAFKA_RETRY_BACKOFF_MS": "1000",
            "LOG_LEVEL": "debug",
        }

        with patch.dict(os.environ, env, clear=True):
            settings = Settings.from_env()

        self.assertEqual(settings.http_host, "127.0.0.1")
        self.assertEqual(settings.http_port, 65535)
        self.assertEqual(settings.postgres_dsn, "postgres://example")
        self.assertEqual(settings.user_service_base_url, "http://user-service.local:8080")
        self.assertEqual(settings.user_service_timeout_seconds, 1)
        self.assertEqual(settings.project_service_grpc_target, "project-service.local:9191")
        self.assertEqual(settings.project_service_internal_token, "token-value")
        self.assertEqual(settings.project_service_grpc_batch_size, 5000)
        self.assertEqual(settings.project_service_grpc_timeout_seconds, 1)
        self.assertEqual(settings.scan_interval_minutes, 1)
        self.assertEqual(settings.scan_window_hours, 336)
        self.assertEqual(settings.scan_past_hours, 8)
        self.assertEqual(settings.default_delivery_hour, 23)
        self.assertEqual(settings.default_timezone, "Europe/Moscow")
        self.assertEqual(settings.delivery_slots, [(8, 30), (18, 0)])
        self.assertEqual(settings.frontend_base_url, "https://frontend.local")
        self.assertEqual(settings.admin_token, "admin-token")
        self.assertEqual(settings.admin_panel_signing_secret, "admin-panel-secret")
        self.assertEqual(settings.email_topic, "custom-topic")
        self.assertEqual(settings.email_kafka_bootstrap_servers, "kafka.local:9092")
        self.assertEqual(settings.schema_registry_url, "http://schema.local:8081")
        self.assertEqual(settings.kafka_producer_retries, 200)
        self.assertEqual(settings.kafka_delivery_timeout_ms, 1000)
        self.assertEqual(settings.kafka_request_timeout_ms, 300000)
        self.assertEqual(settings.kafka_linger_ms, 10)
        self.assertEqual(settings.kafka_batch_size, 65536)
        self.assertEqual(settings.kafka_max_request_size, 10485760)
        self.assertEqual(settings.kafka_retry_backoff_ms, 1000)
        self.assertEqual(settings.log_level, "debug")


if __name__ == "__main__":
    unittest.main()
