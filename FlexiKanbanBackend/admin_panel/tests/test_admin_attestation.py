"""Tests for signed admin-panel request attestation."""

from __future__ import annotations

import hashlib
import hmac
import importlib.util
from pathlib import Path
import sys
import unittest

MODULE_PATH = Path(__file__).resolve().parents[1] / "web" / "admin_attestation.py"
SPEC = importlib.util.spec_from_file_location("admin_panel_admin_attestation", MODULE_PATH)
assert SPEC and SPEC.loader
admin_attestation = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = admin_attestation
SPEC.loader.exec_module(admin_attestation)


class AdminAttestationTestCase(unittest.TestCase):
    def test_build_headers_signs_normalized_admin_identity(self) -> None:
        headers = admin_attestation.build_admin_attestation_headers(
            "secret-value",
            " Admin@Example.com ",
            " ADMIN ",
            now=1234567890,
        )

        payload = "\n".join(("admin-panel", "admin@example.com", "admin", "1234567890"))
        expected_signature = hmac.new(
            b"secret-value",
            payload.encode("utf-8"),
            hashlib.sha256,
        ).hexdigest()
        self.assertEqual(headers["X-Admin-Panel"], "admin-panel")
        self.assertEqual(headers["X-Admin-Panel-Email"], "admin@example.com")
        self.assertEqual(headers["X-Admin-Panel-Role"], "admin")
        self.assertEqual(headers["X-Admin-Panel-Timestamp"], "1234567890")
        self.assertEqual(headers["X-Admin-Panel-Signature"], expected_signature)

    def test_build_headers_requires_registered_admin_role(self) -> None:
        with self.assertRaises(admin_attestation.AdminAttestationError):
            admin_attestation.build_admin_attestation_headers("secret-value", "user@example.com", "user")


if __name__ == "__main__":
    unittest.main(verbosity=2)
