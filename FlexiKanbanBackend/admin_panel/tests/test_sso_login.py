"""Tests for admin panel SSO bootstrap from Bearer tokens."""

from __future__ import annotations

import importlib.util
from pathlib import Path
import sys
from types import ModuleType, SimpleNamespace
import unittest
from unittest.mock import patch

from flask import Flask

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
    security_store.upsert_session_access_token = lambda *args, **kwargs: None
    security_store.is_admin_password_rotation_required = lambda *args, **kwargs: False
    security_store.is_owner_ip_allowed = lambda *args, **kwargs: True

    user_auth_service = sys.modules["admin_panel.services.user_auth_service"]

    class UserAuthError(RuntimeError):
        def __init__(self, message: str, status_code: int = 500):
            super().__init__(message)
            self.status_code = status_code

    user_auth_service.UserAuthError = UserAuthError
    user_auth_service.login = lambda *args, **kwargs: ""
    user_auth_service.fetch_profile = lambda *args, **kwargs: {}
    user_auth_service.rotate_password = lambda *args, **kwargs: None

    priority_email_service = sys.modules["admin_panel.services.priority_email_service"]
    priority_email_service.PriorityEmailServiceError = RuntimeError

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
SESSION_PASSWORD_ROTATION_REQUIRED = AUTH.SESSION_PASSWORD_ROTATION_REQUIRED
SESSION_ROLE = AUTH.SESSION_ROLE


class AdminPanelSSOLoginTestCase(unittest.TestCase):
    def setUp(self) -> None:
        template_dir = ROOT / "templates"
        app = Flask(__name__, template_folder=str(template_dir))
        app.secret_key = "test-secret"
        app.config["ADMIN_CONFIG"] = SimpleNamespace(
            owner_email="owner@example.com",
            admin_password="owner-secret",
            user_service_base="http://user-service:8080",
            state_db_dsn="postgres://admin-panel:test@localhost/admin_panel",
            enforce_owner_ip_allowlist=False,
            admin_password_max_age_days=30,
        )
        app.register_blueprint(VIEWS.bp)
        self.app = app
        self.client = app.test_client()

    @patch.object(VIEWS.security_store, "is_admin_password_rotation_required", return_value=False)
    @patch.object(VIEWS.security_store, "upsert_session_access_token")
    @patch.object(VIEWS.user_auth_service, "fetch_profile")
    def test_login_page_accepts_bearer_and_creates_session(
        self,
        fetch_profile_mock,
        upsert_token_mock,
        rotation_required_mock,
    ) -> None:
        fetch_profile_mock.return_value = {
            "email": "admin@example.com",
            "roles": ["ADMIN"],
        }

        response = self.client.get(
            "/admin/login",
            headers={"Authorization": "Bearer access-token"},
            follow_redirects=False,
        )

        self.assertEqual(response.status_code, 302)
        self.assertTrue(response.headers["Location"].endswith("/admin/"))
        fetch_profile_mock.assert_called_once_with("http://user-service:8080", "access-token")
        upsert_token_mock.assert_called_once()
        rotation_required_mock.assert_called_once()

        with self.client.session_transaction() as sess:
            self.assertTrue(sess.get(SESSION_FLAG))
            self.assertEqual(sess.get(SESSION_EMAIL), "admin@example.com")
            self.assertEqual(sess.get(SESSION_ROLE), "admin")
            self.assertFalse(sess.get(SESSION_PASSWORD_ROTATION_REQUIRED))
            self.assertTrue(str(sess.get(SESSION_ACCESS_TOKEN_REF, "")).strip())

    @patch.object(VIEWS, "_render_dashboard_template", return_value="dashboard")
    @patch.object(VIEWS, "_frontend_available", return_value=False)
    @patch.object(VIEWS.security_store, "is_admin_password_rotation_required", return_value=False)
    @patch.object(VIEWS.security_store, "upsert_session_access_token")
    @patch.object(VIEWS.user_auth_service, "fetch_profile")
    def test_protected_route_bootstraps_session_before_login_required(
        self,
        fetch_profile_mock,
        upsert_token_mock,
        rotation_required_mock,
        frontend_available_mock,
        render_dashboard_mock,
    ) -> None:
        fetch_profile_mock.return_value = {
            "email": "admin@example.com",
            "roles": ["ADMIN"],
        }

        response = self.client.get(
            "/admin/",
            headers={"Authorization": "Bearer access-token"},
            follow_redirects=False,
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.get_data(as_text=True), "dashboard")
        fetch_profile_mock.assert_called_once_with("http://user-service:8080", "access-token")
        upsert_token_mock.assert_called_once()
        rotation_required_mock.assert_called_once()
        frontend_available_mock.assert_called_once()
        render_dashboard_mock.assert_called_once()

    @patch.object(VIEWS.user_auth_service, "fetch_profile")
    def test_login_page_rejects_non_admin_bearer(
        self,
        fetch_profile_mock,
    ) -> None:
        fetch_profile_mock.return_value = {
            "email": "user@example.com",
            "roles": ["USER"],
        }

        response = self.client.get(
            "/admin/login",
            headers={"Authorization": "Bearer access-token"},
            follow_redirects=False,
        )

        self.assertEqual(response.status_code, 200)
        self.assertIn("Доступ разрешён только ролям admin/owner", response.get_data(as_text=True))

        with self.client.session_transaction() as sess:
            self.assertFalse(sess.get(SESSION_FLAG, False))


if __name__ == "__main__":
    unittest.main(verbosity=2)
