"""Tests for admin panel configuration loading."""

from __future__ import annotations

import importlib.util
import os
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

MODULE_PATH = Path(__file__).resolve().parents[1] / "config.py"
SPEC = importlib.util.spec_from_file_location("admin_panel_config", MODULE_PATH)
assert SPEC and SPEC.loader
config = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = config
SPEC.loader.exec_module(config)


LONG_SECRET = "s" * 20


class ConfigLoadTestCase(unittest.TestCase):
    def _base_env(self) -> dict[str, str]:
        return {
            "ADMIN_PANEL_PASSWORD": LONG_SECRET,
            "API_KEYS_ADMIN_TOKEN": LONG_SECRET,
        }

    def test_load_config_defaults_and_normalization(self) -> None:
        env = self._base_env()
        env.update(
            {
                "ADMIN_PANEL_OWNER_EMAIL": "Owner@Example.com",
                "ADMINER_PUBLIC_URL": "/adminer/",
                "LOKI_LOG_SERVICES": "svc-one, svc-two",
            }
        )

        with patch.dict(os.environ, env, clear=True):
            cfg = config.load_config()

        self.assertEqual(cfg.owner_email, "owner@example.com")
        self.assertEqual(cfg.adminer_public_url, "/admin/db/adminer/")
        self.assertEqual(cfg.api_keys_view_token, LONG_SECRET)
        self.assertEqual(cfg.project_internal_token, None)
        self.assertEqual(cfg.user_internal_admin_role_token, None)
        self.assertEqual(cfg.admin_request_signing_secret, None)
        self.assertIn("svc-one", cfg.loki_services)
        self.assertIn("svc-two", cfg.loki_services)

    def test_load_config_rejects_short_admin_password(self) -> None:
        env = self._base_env()
        env["ADMIN_PANEL_PASSWORD"] = "short"

        with patch.dict(os.environ, env, clear=True):
            with self.assertRaises(RuntimeError):
                config.load_config()

    def test_load_config_rejects_short_view_token(self) -> None:
        env = self._base_env()
        env["API_KEYS_VIEW_TOKEN"] = "tiny"

        with patch.dict(os.environ, env, clear=True):
            with self.assertRaises(RuntimeError):
                config.load_config()

    def test_load_config_invalid_adminer_json_raises(self) -> None:
        env = self._base_env()
        env["ADMINER_CONNECTIONS_JSON"] = "{"

        with patch.dict(os.environ, env, clear=True):
            with self.assertRaises(RuntimeError):
                config.load_config()

    def test_load_config_parses_adminer_connections(self) -> None:
        env = self._base_env()
        env["ADMINER_CONNECTIONS_JSON"] = (
            '[{"name":"Main DB","driver":"pgsql","server":"db-1"},'
            '{"name":"Main DB","driver":"mysql","server":"db-2"}]'
        )

        with patch.dict(os.environ, env, clear=True):
            cfg = config.load_config()

        self.assertEqual(len(cfg.adminer_connections), 2)
        self.assertNotEqual(cfg.adminer_connections[0].slug, cfg.adminer_connections[1].slug)
        self.assertEqual(cfg.adminer_connections[0].server, "db-1")
        self.assertEqual(cfg.adminer_connections[1].server, "db-2")

    def test_bool_and_int_env_overrides(self) -> None:
        env = self._base_env()
        env.update(
            {
                "ADMIN_PANEL_SHOW_KEYS": "true",
                "LOKI_QUERY_LIMIT": "123",
                "LOKI_QUERY_WINDOW_MINUTES": "45",
                "ADMIN_PANEL_ADMIN_PASSWORD_MAX_AGE_DAYS": "10",
            }
        )

        with patch.dict(os.environ, env, clear=True):
            cfg = config.load_config()

        self.assertTrue(cfg.keys_section_enabled)
        self.assertEqual(cfg.loki_query_limit, 123)
        self.assertEqual(cfg.loki_query_window_minutes, 45)
        self.assertEqual(cfg.admin_password_max_age_days, 10)

    def test_frontend_public_base_override_is_loaded(self) -> None:
        env = self._base_env()
        env.update(
            {
                "ADMIN_PANEL_FRONTEND_PUBLIC_BASE": "admin/spa/",
            }
        )

        with patch.dict(os.environ, env, clear=True):
            cfg = config.load_config()

        self.assertEqual(cfg.frontend_public_base, "/admin/spa/")

    def test_admin_rest_attestation_config_is_loaded(self) -> None:
        env = self._base_env()
        env.update(
            {
                "USER_INTERNAL_ADMIN_ROLE_TOKEN": "admin-role-token",
                "ADMIN_PANEL_REQUEST_SIGNING_SECRET": "admin-panel-signing-secret",
            }
        )

        with patch.dict(os.environ, env, clear=True):
            cfg = config.load_config()

        self.assertEqual(cfg.user_internal_admin_role_token, "admin-role-token")
        self.assertEqual(cfg.admin_request_signing_secret, "admin-panel-signing-secret")

    def test_invalid_ints_fall_back_to_defaults(self) -> None:
        env = self._base_env()
        env.update(
            {
                "LOKI_QUERY_LIMIT": "not-int",
                "LOKI_QUERY_WINDOW_MINUTES": "0",
                "ADMIN_PANEL_ADMIN_PASSWORD_MAX_AGE_DAYS": "-3",
            }
        )

        with patch.dict(os.environ, env, clear=True):
            cfg = config.load_config()

        self.assertEqual(cfg.loki_query_limit, 300)
        self.assertEqual(cfg.loki_query_window_minutes, 180)
        self.assertEqual(cfg.admin_password_max_age_days, 30)


if __name__ == "__main__":
    unittest.main(verbosity=2)
