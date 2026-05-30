"""Tests for user_service SSO admin bridge."""

from __future__ import annotations

import importlib.util
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

MODULE_PATH = Path(__file__).resolve().parents[1] / "services" / "user_sso_service.py"
SPEC = importlib.util.spec_from_file_location("admin_panel_services_user_sso_service", MODULE_PATH)
assert SPEC and SPEC.loader
user_sso_service = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = user_sso_service
SPEC.loader.exec_module(user_sso_service)


class _FakeResponse:
    def __init__(self, status_code: int, payload: dict | None = None, text: str = "") -> None:
        self.status_code = status_code
        self._payload = payload
        self.text = text
        self.ok = 200 <= status_code < 300

    def json(self) -> dict:
        if self._payload is None:
            raise ValueError("invalid json")
        return self._payload


class UserSSOServiceTestCase(unittest.TestCase):
    @patch.object(user_sso_service.requests, "get")
    def test_fetch_sso_metadata_returns_payload(self, get_mock) -> None:
        get_mock.return_value = _FakeResponse(
            200,
            payload={
                "issuer": "http://95.174.95.196",
                "jwks_uri": "http://95.174.95.196/.well-known/jwks.json",
                "introspection_endpoint": "http://95.174.95.196/oauth2/introspect",
            },
        )

        payload = user_sso_service.fetch_sso_metadata("http://user-service:8080")

        self.assertEqual(payload["issuer"], "http://95.174.95.196")

    @patch.object(user_sso_service.requests, "post")
    def test_create_sso_client_requires_token(self, post_mock) -> None:
        with self.assertRaises(user_sso_service.UserSSOServiceError) as ctx:
            user_sso_service.create_sso_client("http://user-service:8080", None, "laptop")

        self.assertIn("USER_INTERNAL_API_TOKEN", str(ctx.exception))
        post_mock.assert_not_called()

    @patch.object(user_sso_service.requests, "post")
    def test_rotate_sso_client_secret_returns_json(self, post_mock) -> None:
        post_mock.return_value = _FakeResponse(
            200,
            payload={
                "clientId": "svc_demo",
                "clientSecret": "sso_secret",
            },
        )

        payload = user_sso_service.rotate_sso_client_secret(
            "http://user-service:8080",
            "token",
            "svc_demo",
        )

        self.assertEqual(payload["clientId"], "svc_demo")
        self.assertEqual(payload["clientSecret"], "sso_secret")


if __name__ == "__main__":
    unittest.main(verbosity=2)
