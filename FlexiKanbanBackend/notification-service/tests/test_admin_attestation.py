from __future__ import annotations

import hashlib
import hmac
import sys
import time
import unittest
from types import ModuleType
from unittest.mock import patch

from fastapi import HTTPException


def _install_api_dependency_stubs() -> None:
    database = ModuleType("src.database")
    database.NotificationRepository = object

    email_publisher = ModuleType("src.email_publisher")
    email_publisher.EmailKafkaPublisher = object

    scheduler = ModuleType("src.scheduler")
    scheduler.NotificationScheduler = object

    sys.modules.setdefault("src.database", database)
    sys.modules.setdefault("src.email_publisher", email_publisher)
    sys.modules.setdefault("src.scheduler", scheduler)


_install_api_dependency_stubs()

from src.api import _require_admin_panel_attestation


SIGNING_SECRET = "admin-panel-signing-secret"


def _signed_values(now: int) -> tuple[str, str, str, str, str]:
    email = "admin@example.com"
    role = "admin"
    timestamp = str(now)
    payload = "\n".join(("admin-panel", email, role, timestamp))
    signature = hmac.new(
        SIGNING_SECRET.encode("utf-8"),
        payload.encode("utf-8"),
        hashlib.sha256,
    ).hexdigest()
    return "admin-panel", email, role, timestamp, signature


class NotificationAdminAttestationTestCase(unittest.TestCase):
    def test_rejects_missing_attestation(self) -> None:
        with self.assertRaises(HTTPException) as ctx:
            _require_admin_panel_attestation(
                SIGNING_SECRET,
                None,
                None,
                None,
                None,
                None,
            )

        self.assertEqual(ctx.exception.status_code, 403)

    def test_accepts_signed_admin_panel_request(self) -> None:
        now = int(time.time())
        _require_admin_panel_attestation(SIGNING_SECRET, *_signed_values(now))

    def test_rejects_stale_attestation(self) -> None:
        now = 1_700_000_000
        with patch("src.api.time.time", return_value=now + 301):
            with self.assertRaises(HTTPException) as ctx:
                _require_admin_panel_attestation(SIGNING_SECRET, *_signed_values(now))

        self.assertEqual(ctx.exception.status_code, 403)


if __name__ == "__main__":
    unittest.main()
