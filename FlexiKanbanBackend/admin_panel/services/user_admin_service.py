"""Internal user-service admin role operations."""

from __future__ import annotations

from typing import Any

import requests


class UserAdminServiceError(RuntimeError):
    """Raised when user-service internal admin-role operation fails."""

    def __init__(self, message: str, status_code: int = 502) -> None:
        super().__init__(message)
        self.status_code = status_code


def _internal_headers(
    token: str,
    admin_role_token: str | None = None,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, str]:
    headers = {
        "Accept": "application/json",
        "Content-Type": "application/json",
        "X-Internal-Token": token,
    }
    if (admin_role_token or "").strip():
        headers["X-Internal-Admin-Token"] = str(admin_role_token).strip()
    if admin_headers:
        headers.update(admin_headers)
    return headers


def _extract_error_message(response: requests.Response) -> str:
    message = f"user-service returned {response.status_code}"
    try:
        payload = response.json()
        detail = payload.get("error") or payload.get("message") or payload.get("detail")
        if detail:
            return str(detail)
    except ValueError:
        raw = response.text.strip()
        if raw:
            return raw[:300]
    return message


def _required_token(internal_token: str | None) -> str:
    token = (internal_token or "").strip()
    if not token:
        raise UserAdminServiceError("USER_INTERNAL_API_TOKEN не настроен", status_code=503)
    return token


def _required_admin_role_token(admin_role_token: str | None) -> str:
    token = (admin_role_token or "").strip()
    if not token:
        raise UserAdminServiceError("USER_INTERNAL_ADMIN_ROLE_TOKEN не настроен", status_code=503)
    return token


def grant_admin_role(
    base_url: str,
    internal_token: str | None,
    admin_role_token: str | None,
    email: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)
    role_token = _required_admin_role_token(admin_role_token)

    candidate = (email or "").strip().lower()
    if not candidate:
        raise UserAdminServiceError("email обязателен", status_code=400)

    try:
        response = requests.post(
            f"{base_url.rstrip('/')}/api/users/internal/roles/admin",
            json={"email": candidate},
            headers=_internal_headers(token, role_token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserAdminServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserAdminServiceError(_extract_error_message(response), status_code=response.status_code)

    try:
        data = response.json()
    except ValueError as exc:
        raise UserAdminServiceError("user-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(data, dict):
        raise UserAdminServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return data


def list_admin_roles(
    base_url: str,
    internal_token: str | None,
    admin_role_token: str | None,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)
    role_token = _required_admin_role_token(admin_role_token)

    try:
        response = requests.get(
            f"{base_url.rstrip('/')}/api/users/internal/roles/admin",
            headers=_internal_headers(token, role_token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserAdminServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserAdminServiceError(_extract_error_message(response), status_code=response.status_code)

    try:
        payload = response.json()
    except ValueError as exc:
        raise UserAdminServiceError("user-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(payload, dict):
        raise UserAdminServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return payload


def revoke_admin_role(
    base_url: str,
    internal_token: str | None,
    admin_role_token: str | None,
    email: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)
    role_token = _required_admin_role_token(admin_role_token)
    candidate = (email or "").strip().lower()
    if not candidate:
        raise UserAdminServiceError("email обязателен", status_code=400)

    try:
        response = requests.delete(
            f"{base_url.rstrip('/')}/api/users/internal/roles/admin",
            params={"email": candidate},
            headers=_internal_headers(token, role_token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserAdminServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserAdminServiceError(_extract_error_message(response), status_code=response.status_code)

    try:
        payload = response.json()
    except ValueError as exc:
        raise UserAdminServiceError("user-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(payload, dict):
        raise UserAdminServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return payload


__all__ = [
    "UserAdminServiceError",
    "grant_admin_role",
    "list_admin_roles",
    "revoke_admin_role",
]
