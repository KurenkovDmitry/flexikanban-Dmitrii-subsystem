from __future__ import annotations

import json
from dataclasses import dataclass
from urllib import error, request
from uuid import UUID


class UserSSOAuthError(RuntimeError):
    def __init__(self, message: str, status_code: int = 500):
        super().__init__(message)
        self.status_code = status_code


def _normalize_role_name(role: str | None) -> str | None:
    candidate = str(role or "").strip().upper()
    if candidate == "":
        return None
    if not candidate.startswith("ROLE_"):
        candidate = f"ROLE_{candidate}"
    return candidate


def _normalize_roles(raw_roles: object) -> tuple[str, ...]:
    if raw_roles is None:
        return ()

    if isinstance(raw_roles, (str, bytes)):
        items = [raw_roles]
    elif isinstance(raw_roles, list | tuple | set):
        items = list(raw_roles)
    else:
        items = [raw_roles]

    normalized: list[str] = []
    seen: set[str] = set()
    for item in items:
        if isinstance(item, dict):
            item = item.get("authority")
        role_name = _normalize_role_name(str(item or ""))
        if role_name is None or role_name in seen:
            continue
        seen.add(role_name)
        normalized.append(role_name)
    return tuple(normalized)


def _extract_error_message(payload: bytes, fallback: str) -> str:
    try:
        data = json.loads(payload.decode("utf-8"))
    except (UnicodeDecodeError, json.JSONDecodeError):
        return fallback
    if isinstance(data, dict):
        detail = data.get("detail") or data.get("error") or data.get("message")
        if detail:
            return str(detail)
    return fallback


@dataclass(frozen=True)
class AuthenticatedUser:
    user_id: UUID
    email: str
    roles: tuple[str, ...]
    safe_mode: bool = False

    def has_role(self, role: str) -> bool:
        normalized = _normalize_role_name(role)
        return normalized is not None and normalized in self.roles


class UserSSOAuthClient:
    def __init__(self, base_url: str, timeout_seconds: int = 5):
        self.base_url = str(base_url or "").strip()
        self.timeout_seconds = max(int(timeout_seconds), 1)

    def authenticate(self, authorization: str | None) -> AuthenticatedUser:
        return self.fetch_profile(self._extract_bearer_token(authorization))

    def fetch_profile(self, access_token: str) -> AuthenticatedUser:
        if self.base_url == "":
            raise UserSSOAuthError("notification user-service base URL is not configured", 503)

        req = request.Request(
            f"{self.base_url.rstrip('/')}/api/users/profile/me",
            headers={
                "Authorization": f"Bearer {access_token}",
                "Accept": "application/json",
            },
            method="GET",
        )

        try:
            with request.urlopen(req, timeout=self.timeout_seconds) as response:
                payload = response.read()
        except error.HTTPError as exc:
            body = exc.read()
            message = _extract_error_message(body, "failed to authenticate against user-service")
            if exc.code in {400, 401, 403}:
                status_code = exc.code
            elif exc.code >= 500:
                status_code = 503
            else:
                status_code = 502
            raise UserSSOAuthError(message, status_code) from exc
        except error.URLError as exc:
            raise UserSSOAuthError("user-service SSO is unavailable", 503) from exc

        try:
            data = json.loads(payload.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise UserSSOAuthError("user-service returned invalid profile payload", 502) from exc
        return self._profile_from_payload(data)

    def _extract_bearer_token(self, authorization: str | None) -> str:
        raw_value = str(authorization or "").strip()
        if raw_value == "":
            raise UserSSOAuthError("Authorization Bearer token is required", 401)

        scheme, _, token = raw_value.partition(" ")
        if scheme.lower() != "bearer" or token.strip() == "":
            raise UserSSOAuthError("Authorization Bearer token is required", 401)
        return token.strip()

    def _profile_from_payload(self, payload: object) -> AuthenticatedUser:
        if not isinstance(payload, dict):
            raise UserSSOAuthError("user-service returned invalid profile payload", 502)

        user_id_raw = str(payload.get("id", "")).strip()
        try:
            user_id = UUID(user_id_raw)
        except ValueError as exc:
            raise UserSSOAuthError("user-service profile id is invalid", 502) from exc

        email = str(payload.get("email", "")).strip().lower()
        if email == "":
            raise UserSSOAuthError("user-service profile email is required", 502)

        if payload.get("enable") is False:
            raise UserSSOAuthError("disabled users cannot access notifications", 403)
        if payload.get("locked") is True:
            raise UserSSOAuthError("locked users cannot access notifications", 403)

        return AuthenticatedUser(
            user_id=user_id,
            email=email,
            roles=_normalize_roles(payload.get("roles")),
            safe_mode=bool(payload.get("safeMode", False)),
        )


__all__ = [
    "AuthenticatedUser",
    "UserSSOAuthClient",
    "UserSSOAuthError",
]
