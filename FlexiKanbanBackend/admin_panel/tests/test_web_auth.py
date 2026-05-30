"""Tests for session-based auth helpers and decorators."""

from __future__ import annotations

import importlib.util
from pathlib import Path
import sys
import unittest

from flask import Blueprint, Flask, session

MODULE_PATH = Path(__file__).resolve().parents[1] / "web" / "auth.py"
SPEC = importlib.util.spec_from_file_location("admin_panel_web_auth", MODULE_PATH)
assert SPEC and SPEC.loader
AUTH = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = AUTH
SPEC.loader.exec_module(AUTH)

SESSION_FLAG = AUTH.SESSION_FLAG
SESSION_PASSWORD_ROTATION_REQUIRED = AUTH.SESSION_PASSWORD_ROTATION_REQUIRED
SESSION_ROLE = AUTH.SESSION_ROLE
admin_required = AUTH.admin_required
current_role = AUTH.current_role
is_admin = AUTH.is_admin
is_owner = AUTH.is_owner
logged_in = AUTH.logged_in
login_required = AUTH.login_required
owner_required = AUTH.owner_required
password_rotation_required = AUTH.password_rotation_required


class WebAuthTestCase(unittest.TestCase):
    def setUp(self) -> None:
        app = Flask(__name__)
        app.secret_key = "test-secret"

        bp = Blueprint("admin", __name__)

        @bp.route("/admin/login")
        def login() -> str:
            return "login"

        @bp.route("/admin/logout")
        def logout() -> str:
            return "logout"

        @bp.route("/admin/password/rotate")
        @login_required
        def rotate_password() -> str:
            return "rotate"

        @bp.route("/admin/dashboard")
        def dashboard() -> str:
            return "dashboard"

        @bp.route("/admin/protected")
        @login_required
        def protected() -> str:
            return "protected"

        @bp.route("/admin/admin-only")
        @admin_required
        def admin_only() -> str:
            return "admin"

        @bp.route("/admin/owner-only")
        @owner_required
        def owner_only() -> str:
            return "owner"

        app.register_blueprint(bp)
        self.app = app
        self.client = app.test_client()

    def _set_session(self, *, role: str = "", logged: bool = True, rotate_required: bool = False) -> None:
        with self.client.session_transaction() as sess:
            sess[SESSION_FLAG] = logged
            sess[SESSION_ROLE] = role
            sess[SESSION_PASSWORD_ROTATION_REQUIRED] = rotate_required

    def test_logged_in_false_when_flag_missing(self) -> None:
        with self.app.test_request_context("/"):
            self.assertFalse(logged_in())

    def test_logged_in_true_when_flag_set(self) -> None:
        with self.app.test_request_context("/"):
            session[SESSION_FLAG] = True
            self.assertTrue(logged_in())

    def test_current_role_normalizes_case_and_spaces(self) -> None:
        with self.app.test_request_context("/"):
            session[SESSION_ROLE] = "  OWNER  "
            self.assertEqual(current_role(), "owner")

    def test_is_owner_and_is_admin(self) -> None:
        with self.app.test_request_context("/"):
            session[SESSION_ROLE] = "owner"
            self.assertTrue(is_owner())
            self.assertTrue(is_admin())

    def test_password_rotation_required_flag(self) -> None:
        with self.app.test_request_context("/"):
            session[SESSION_PASSWORD_ROTATION_REQUIRED] = True
            self.assertTrue(password_rotation_required())

    def test_login_required_redirects_to_login_and_sets_next(self) -> None:
        response = self.client.get("/admin/protected", follow_redirects=False)
        self.assertEqual(response.status_code, 302)
        self.assertTrue(response.headers["Location"].endswith("/admin/login"))

        with self.client.session_transaction() as sess:
            self.assertEqual(sess.get("next"), "/admin/protected")

    def test_login_required_allows_logged_session(self) -> None:
        self._set_session(role="admin", logged=True)
        response = self.client.get("/admin/protected")
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.get_data(as_text=True), "protected")

    def test_login_required_redirects_to_rotate_when_required(self) -> None:
        self._set_session(role="admin", logged=True, rotate_required=True)
        response = self.client.get("/admin/protected", follow_redirects=False)
        self.assertEqual(response.status_code, 302)
        self.assertTrue(response.headers["Location"].endswith("/admin/password/rotate"))

    def test_admin_required_rejects_non_admin(self) -> None:
        self._set_session(role="user", logged=True)
        response = self.client.get("/admin/admin-only", follow_redirects=False)
        self.assertEqual(response.status_code, 302)
        self.assertTrue(response.headers["Location"].endswith("/admin/dashboard"))

    def test_owner_required_rejects_non_owner(self) -> None:
        self._set_session(role="admin", logged=True)
        response = self.client.get("/admin/owner-only", follow_redirects=False)
        self.assertEqual(response.status_code, 302)
        self.assertTrue(response.headers["Location"].endswith("/admin/dashboard"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
