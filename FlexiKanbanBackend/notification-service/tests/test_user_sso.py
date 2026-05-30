from __future__ import annotations

import io
import json
import unittest
from urllib import error
from unittest.mock import patch
from uuid import uuid4

from src.user_sso import UserSSOAuthClient, UserSSOAuthError


class _FakeHTTPResponse:
    def __init__(self, payload: dict):
        self._payload = json.dumps(payload).encode("utf-8")

    def read(self) -> bytes:
        return self._payload

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc, tb):
        return False


class UserSSOAuthClientTestCase(unittest.TestCase):
    def test_authenticate_requires_bearer_token(self) -> None:
        client = UserSSOAuthClient("http://user-service:8080")

        with self.assertRaises(UserSSOAuthError) as ctx:
            client.authenticate(None)

        self.assertEqual(ctx.exception.status_code, 401)

    @patch("src.user_sso.request.urlopen")
    def test_fetch_profile_parses_valid_response(self, urlopen_mock) -> None:
        user_id = uuid4()
        urlopen_mock.return_value = _FakeHTTPResponse(
            {
                "id": str(user_id),
                "email": "User@Example.com",
                "roles": ["admin", "ROLE_USER"],
                "enable": True,
                "locked": False,
                "safeMode": True,
            }
        )
        client = UserSSOAuthClient("http://user-service:8080")

        user = client.authenticate("Bearer access-token")

        self.assertEqual(user.user_id, user_id)
        self.assertEqual(user.email, "user@example.com")
        self.assertEqual(user.roles, ("ROLE_ADMIN", "ROLE_USER"))
        self.assertTrue(user.safe_mode)

    @patch("src.user_sso.request.urlopen")
    def test_fetch_profile_rejects_locked_user(self, urlopen_mock) -> None:
        urlopen_mock.return_value = _FakeHTTPResponse(
            {
                "id": str(uuid4()),
                "email": "user@example.com",
                "roles": ["ROLE_USER"],
                "enable": True,
                "locked": True,
            }
        )
        client = UserSSOAuthClient("http://user-service:8080")

        with self.assertRaises(UserSSOAuthError) as ctx:
            client.authenticate("Bearer access-token")

        self.assertEqual(ctx.exception.status_code, 403)

    @patch("src.user_sso.request.urlopen")
    def test_fetch_profile_surfaces_upstream_auth_error(self, urlopen_mock) -> None:
        urlopen_mock.side_effect = error.HTTPError(
            url="http://user-service:8080/api/users/profile/me",
            code=401,
            msg="Unauthorized",
            hdrs=None,
            fp=io.BytesIO(b'{"error":"bad token"}'),
        )
        client = UserSSOAuthClient("http://user-service:8080")

        with self.assertRaises(UserSSOAuthError) as ctx:
            client.authenticate("Bearer bad-token")

        self.assertEqual(ctx.exception.status_code, 401)
        self.assertEqual(str(ctx.exception), "bad token")


if __name__ == "__main__":
    unittest.main()
