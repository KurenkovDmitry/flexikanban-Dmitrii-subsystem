"""Internal user access helpers for admin consent and impersonation."""

from __future__ import annotations

from typing import Any

import requests


class UserAccessServiceError(RuntimeError):
    """Raised when user-service access helpers fail."""

    def __init__(self, message: str, status_code: int = 502) -> None:
        super().__init__(message)
        self.status_code = status_code


def _required_token(internal_token: str | None) -> str:
    token = (internal_token or "").strip()
    if not token:
        raise UserAccessServiceError("USER_INTERNAL_API_TOKEN не настроен", status_code=503)
    return token


def _headers(token: str, admin_headers: dict[str, str] | None = None) -> dict[str, str]:
    return {
        "Accept": "application/json",
        "Content-Type": "application/json",
        "X-Internal-Token": token,
        **(admin_headers or {}),
    }


def _extract_error(response: requests.Response) -> str:
    message = f"user-service returned {response.status_code}"
    try:
        payload = response.json()
    except ValueError:
        payload = None
    if isinstance(payload, dict):
        detail = payload.get("error") or payload.get("message") or payload.get("detail")
        if detail:
            return str(detail)
    raw = response.text.strip()
    if raw:
        return raw[:300]
    return message


def fetch_user_context(
    base_url: str,
    internal_token: str | None,
    user_id: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)
    candidate = (user_id or "").strip()
    if not candidate:
        raise UserAccessServiceError("user_id обязателен", status_code=400)

    try:
        response = requests.get(
            f"{base_url.rstrip('/')}/api/users/internal/context",
            params={"userId": candidate},
            headers=_headers(token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserAccessServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserAccessServiceError(_extract_error(response), status_code=response.status_code)
    try:
        payload = response.json()
    except ValueError as exc:
        raise UserAccessServiceError("user-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(payload, dict):
        raise UserAccessServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return payload


def issue_impersonation_access(
    base_url: str,
    internal_token: str | None,
    user_id: str,
    requested_by: str,
    expires_at: str,
    delete_access_expires_at: str | None = None,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)
    candidate = (user_id or "").strip()
    if not candidate:
        raise UserAccessServiceError("user_id обязателен", status_code=400)
    if not expires_at.strip():
        raise UserAccessServiceError("expires_at обязателен", status_code=400)

    payload: dict[str, Any] = {
        "userId": candidate,
        "requestedBy": (requested_by or "").strip().lower(),
        "expiresAt": expires_at.strip(),
    }
    if delete_access_expires_at:
        payload["deleteAccessExpiresAt"] = delete_access_expires_at.strip()

    try:
        response = requests.post(
            f"{base_url.rstrip('/')}/api/users/internal/impersonation-token",
            json=payload,
            headers=_headers(token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserAccessServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserAccessServiceError(_extract_error(response), status_code=response.status_code)
    try:
        body = response.json()
    except ValueError as exc:
        raise UserAccessServiceError("user-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(body, dict):
        raise UserAccessServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return body


__all__ = ["UserAccessServiceError", "fetch_user_context", "issue_impersonation_access"]
