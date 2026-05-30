"""Tests for the admin panel priority email client."""

from __future__ import annotations

import importlib.util
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock, patch

ROOT = Path(__file__).resolve().parents[1]
MODULE_PATH = ROOT / "services" / "priority_email_service.py"
SPEC = importlib.util.spec_from_file_location("admin_panel_priority_email_service", MODULE_PATH)
assert SPEC and SPEC.loader
SERVICE = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = SERVICE
SPEC.loader.exec_module(SERVICE)


class PriorityEmailServiceTestCase(unittest.TestCase):
    @patch.object(SERVICE.requests, "post")
    def test_send_priority_email_forwards_bearer_token(self, post_mock) -> None:
        response = Mock()
        response.ok = True
        response.json.return_value = {"message_id": "msg-1", "topic": "priority-email"}
        post_mock.return_value = response

        result = SERVICE.send_priority_email(
            "http://email-service:8085",
            "Admin@Test.com",
            "Maintenance",
            "Body",
            access_token="sso-token",
        )

        self.assertEqual(result["message_id"], "msg-1")
        post_mock.assert_called_once()
        _, kwargs = post_mock.call_args
        self.assertEqual(kwargs["json"]["to"], "admin@test.com")
        self.assertEqual(kwargs["headers"]["Authorization"], "Bearer sso-token")


if __name__ == "__main__":
    unittest.main(verbosity=2)
