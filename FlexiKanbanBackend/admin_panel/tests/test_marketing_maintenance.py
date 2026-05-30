"""Tests for admin-panel maintenance email sending."""

from __future__ import annotations

import importlib.util
from pathlib import Path
import sys
from types import ModuleType, SimpleNamespace
import unittest
from unittest.mock import patch

from flask import Flask, session

ROOT = Path(__file__).resolve().parents[1]


def _ensure_package(name: str, path: Path) -> ModuleType:
    module = sys.modules.get(name)
    if module is None:
        module = ModuleType(name)
        module.__path__ = [str(path)]
        sys.modules[name] = module
    return module


def _load_module(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, path)
    assert spec and spec.loader
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


def _stub_services_package() -> None:
    services_pkg = _ensure_package("admin_panel.services", ROOT / "services")

    def _module(name: str) -> ModuleType:
        full_name = f"admin_panel.services.{name}"
        module = ModuleType(full_name)
        sys.modules[full_name] = module
        setattr(services_pkg, name, module)
        return module

    for name in [
        "key_service",
        "log_service",
        "loki_service",
        "moderation_service",
        "notification_service",
        "priority_email_service",
        "project_insights_service",
        "security_store",
        "swagger_service",
        "user_access_service",
        "user_admin_service",
        "user_auth_service",
        "user_sso_service",
    ]:
        _module(name)

    security_store = sys.modules["admin_panel.services.security_store"]
    security_store.delete_session_access_token = lambda *args, **kwargs: None
    security_store.get_session_access_token = lambda *args, **kwargs: None
    security_store.is_admin_password_rotation_required = lambda *args, **kwargs: False
    security_store.is_owner_ip_allowed = lambda *args, **kwargs: True
    security_store.log_marketing_campaign = lambda *args, **kwargs: {"id": "campaign-1"}
    security_store.upsert_session_access_token = lambda *args, **kwargs: None

    user_auth_service = sys.modules["admin_panel.services.user_auth_service"]

    class UserAuthError(RuntimeError):
        def __init__(self, message: str, status_code: int = 500):
            super().__init__(message)
            self.status_code = status_code

    user_auth_service.UserAuthError = UserAuthError
    user_auth_service.fetch_profile = lambda *args, **kwargs: {}
    user_auth_service.list_marketing_subscribers = lambda *args, **kwargs: []
    user_auth_service.login = lambda *args, **kwargs: ""
    user_auth_service.rotate_password = lambda *args, **kwargs: None

    priority_email_service = sys.modules["admin_panel.services.priority_email_service"]

    class PriorityEmailServiceError(RuntimeError):
        def __init__(self, message: str, status_code: int = 502):
            super().__init__(message)
            self.status_code = status_code

    priority_email_service.PriorityEmailServiceError = PriorityEmailServiceError
    priority_email_service.send_priority_email = lambda *args, **kwargs: {"message_id": "msg-1", "topic": "priority"}

    swagger_service = sys.modules["admin_panel.services.swagger_service"]
    swagger_service.prepare_forward_headers = lambda items: dict(items)

    docs_service = ModuleType("admin_panel.services.docs_service")
    docs_service.scan_documents = lambda *args, **kwargs: []
    docs_service.render_document = lambda *args, **kwargs: ""
    docs_service.resolve_asset_path = lambda *args, **kwargs: None
    docs_service.asset_mimetype = lambda *args, **kwargs: None
    docs_service.list_diagram_assets = lambda *args, **kwargs: None
    sys.modules[docs_service.__name__] = docs_service
    setattr(services_pkg, "docs_service", docs_service)

    docs_search_pkg = ModuleType("admin_panel.services.docs_search")
    docs_search_pkg.get_docs_search_service = lambda *args, **kwargs: None
    sys.modules[docs_search_pkg.__name__] = docs_search_pkg
    setattr(services_pkg, "docs_search", docs_search_pkg)


_ensure_package("admin_panel", ROOT)
_ensure_package("admin_panel.web", ROOT / "web")
_load_module("admin_panel.config", ROOT / "config.py")
_stub_services_package()
AUTH = _load_module("admin_panel.web.auth", ROOT / "web" / "auth.py")
VIEWS = _load_module("admin_panel.web.views", ROOT / "web" / "views.py")

SESSION_ACCESS_TOKEN_REF = AUTH.SESSION_ACCESS_TOKEN_REF
SESSION_EMAIL = AUTH.SESSION_EMAIL
SESSION_FLAG = AUTH.SESSION_FLAG
SESSION_ROLE = AUTH.SESSION_ROLE


class AdminPanelMaintenanceMailTestCase(unittest.TestCase):
    def setUp(self) -> None:
        template_dir = ROOT / "templates"
        app = Flask(__name__, template_folder=str(template_dir))
        app.secret_key = "test-secret"
        app.config["ADMIN_CONFIG"] = SimpleNamespace(
            owner_email="owner@example.com",
            admin_password="owner-secret",
            user_service_base="http://user-service:8080",
            user_internal_api_token="internal-token",
            user_internal_admin_role_token="admin-role-token",
            admin_request_signing_secret="admin-panel-signing-secret",
            email_service_base="http://email-service:8085",
            state_db_dsn="postgres://admin-panel:test@localhost/admin_panel",
            enforce_owner_ip_allowlist=False,
            admin_password_max_age_days=30,
        )
        app.register_blueprint(VIEWS.bp)
        self.app = app
        self.client = app.test_client()

    def _set_admin_session(self, *, token_ref: str = "11111111-1111-1111-1111-111111111111") -> None:
        with self.client.session_transaction() as sess:
            sess[SESSION_FLAG] = True
            sess[SESSION_ROLE] = "admin"
            sess[SESSION_EMAIL] = "admin@example.com"
            sess[SESSION_ACCESS_TOKEN_REF] = token_ref

    @patch.object(VIEWS.security_store, "log_marketing_campaign", return_value={"id": "campaign-1"})
    @patch.object(VIEWS.priority_email_service, "send_priority_email")
    @patch.object(VIEWS.security_store, "get_session_access_token", return_value="session-access-token")
    def test_maintenance_send_uses_session_access_token_and_manual_recipients(
        self,
        get_token_mock,
        send_email_mock,
        log_campaign_mock,
    ) -> None:
        self._set_admin_session()
        send_email_mock.side_effect = [
            {"message_id": "msg-1", "topic": "priority"},
            {"message_id": "msg-2", "topic": "priority"},
        ]

        response = self.client.post(
            "/admin/api/marketing/maintenance/send",
            json={
                "manual_recipients": "User1@example.com\nuser2@example.com",
                "subject": "Maintenance",
                "body": "We are temporarily unavailable",
            },
        )

        self.assertEqual(response.status_code, 200)
        payload = response.get_json()
        assert isinstance(payload, dict)
        self.assertEqual(payload["recipients_total"], 2)
        self.assertEqual(payload["send_result"]["sent_count"], 2)
        self.assertEqual(send_email_mock.call_count, 2)
        self.assertEqual(send_email_mock.call_args_list[0].args[:4], (
            "http://email-service:8085",
            "user1@example.com",
            "Maintenance",
            "We are temporarily unavailable",
        ))
        self.assertEqual(send_email_mock.call_args_list[0].kwargs["access_token"], "session-access-token")
        get_token_mock.assert_called_once_with(
            "postgres://admin-panel:test@localhost/admin_panel",
            "11111111-1111-1111-1111-111111111111",
        )
        log_campaign_mock.assert_called_once()
        self.assertEqual(log_campaign_mock.call_args.kwargs["payload"]["mode"], "maintenance-direct")

    @patch.object(VIEWS.security_store, "get_session_access_token", return_value=None)
    def test_maintenance_send_requires_sso_access_token(self, get_token_mock) -> None:
        self._set_admin_session()

        response = self.client.post(
            "/admin/api/marketing/maintenance/send",
            json={
                "manual_recipients": "user@example.com",
                "subject": "Maintenance",
                "body": "Body",
            },
        )

        self.assertEqual(response.status_code, 401)
        payload = response.get_json()
        assert isinstance(payload, dict)
        self.assertIn("SSO access token", payload["error"])
        get_token_mock.assert_called_once()

    @patch.object(VIEWS.security_store, "log_marketing_campaign", return_value={"id": "campaign-1"})
    @patch.object(VIEWS.priority_email_service, "send_priority_email", return_value={"message_id": "msg-1", "topic": "priority"})
    @patch.object(VIEWS.security_store, "get_session_access_token", return_value="session-access-token")
    @patch.object(VIEWS.user_auth_service, "list_marketing_subscribers")
    def test_maintenance_send_keeps_manual_recipients_when_subscribers_unavailable(
        self,
        list_subscribers_mock,
        get_token_mock,
        send_email_mock,
        log_campaign_mock,
    ) -> None:
        self._set_admin_session()
        list_subscribers_mock.side_effect = VIEWS.user_auth_service.UserAuthError("user-service down", 503)

        response = self.client.post(
            "/admin/api/marketing/maintenance/send",
            json={
                "manual_recipients": "manual@example.com",
                "use_marketing_subscribers": True,
                "subject": "Maintenance",
                "body": "Body",
            },
        )

        self.assertEqual(response.status_code, 200)
        payload = response.get_json()
        assert isinstance(payload, dict)
        self.assertEqual(payload["recipients_total"], 1)
        self.assertEqual(len(payload["warnings"]), 1)
        self.assertIn("user-service down", payload["warnings"][0])
        send_email_mock.assert_called_once()
        get_token_mock.assert_called_once()
        log_campaign_mock.assert_called_once()

    @patch.object(VIEWS.priority_email_service, "send_priority_email", return_value={"message_id": "msg-1", "topic": "priority"})
    @patch.object(VIEWS.security_store, "get_session_access_token", return_value="session-access-token")
    def test_user_access_email_delivery_uses_session_access_token(self, get_token_mock, send_email_mock) -> None:
        with self.app.test_request_context("/admin/api/user-access/request"):
            session[SESSION_ACCESS_TOKEN_REF] = "11111111-1111-1111-1111-111111111111"

            result = VIEWS._deliver_user_access_request(
                self.app.config["ADMIN_CONFIG"],
                {
                    "delivery_channel": "email",
                    "access_scope": "insights",
                    "requested_by": "admin@example.com",
                    "reason": "Need review",
                    "expires_at": "2026-03-25T12:00:00Z",
                },
                "https://example.com/approve",
                {"email": "target@example.com"},
            )

        self.assertEqual(result["recipient"], "target@example.com")
        self.assertEqual(send_email_mock.call_args.args[0], "http://email-service:8085")
        self.assertEqual(send_email_mock.call_args.args[1], "target@example.com")
        self.assertTrue(send_email_mock.call_args.args[2].startswith("Подтвердите"))
        self.assertIn("Ссылка для подтверждения: https://example.com/approve", send_email_mock.call_args.args[3])
        self.assertEqual(send_email_mock.call_args.kwargs["access_token"], "session-access-token")
        get_token_mock.assert_called_once_with(
            "postgres://admin-panel:test@localhost/admin_panel",
            "11111111-1111-1111-1111-111111111111",
        )


if __name__ == "__main__":
    unittest.main(verbosity=2)
