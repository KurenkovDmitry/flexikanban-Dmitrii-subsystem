"""SSO management and discovery bridge to user-service."""

from __future__ import annotations

from typing import Any

import requests


class UserSSOServiceError(RuntimeError):
    """Raised when user-service SSO operation fails."""

    def __init__(self, message: str, status_code: int = 502) -> None:
        super().__init__(message)
        self.status_code = status_code


def _extract_error_message(response: requests.Response, fallback: str) -> str:
    try:
        payload = response.json()
        if isinstance(payload, dict):
            detail = payload.get("error") or payload.get("message") or payload.get("detail")
            if detail:
                return str(detail)
    except ValueError:
        raw = response.text.strip()
        if raw:
            return raw[:300]
    return fallback


def _required_token(internal_token: str | None) -> str:
    token = (internal_token or "").strip()
    if not token:
        raise UserSSOServiceError("USER_INTERNAL_API_TOKEN не настроен", status_code=503)
    return token


def _internal_headers(token: str, admin_headers: dict[str, str] | None = None) -> dict[str, str]:
    headers = {
        "Accept": "application/json",
        "Content-Type": "application/json",
        "X-Internal-Token": token,
    }
    if admin_headers:
        headers.update(admin_headers)
    return headers


def fetch_sso_metadata(base_url: str) -> dict[str, Any]:
    try:
        response = requests.get(
            f"{base_url.rstrip('/')}/.well-known/oauth-authorization-server",
            headers={"Accept": "application/json"},
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserSSOServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserSSOServiceError(
            _extract_error_message(response, "Не удалось получить SSO metadata"),
            status_code=response.status_code,
        )

    try:
        payload = response.json()
    except ValueError as exc:
        raise UserSSOServiceError("user-service вернул невалидный JSON metadata", status_code=502) from exc
    if not isinstance(payload, dict):
        raise UserSSOServiceError("user-service вернул неожиданный формат SSO metadata", status_code=502)
    return payload


def list_sso_clients(
    base_url: str,
    internal_token: str | None,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)
    try:
        response = requests.get(
            f"{base_url.rstrip('/')}/api/users/internal/sso/clients",
            headers=_internal_headers(token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserSSOServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserSSOServiceError(
            _extract_error_message(response, "Не удалось получить список SSO клиентов"),
            status_code=response.status_code,
        )

    try:
        payload = response.json()
    except ValueError as exc:
        raise UserSSOServiceError("user-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(payload, dict):
        raise UserSSOServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return payload


def create_sso_client(
    base_url: str,
    internal_token: str | None,
    display_name: str,
    description: str = "",
    allow_introspection: bool = True,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)
    payload = {
        "displayName": str(display_name or "").strip(),
        "description": str(description or "").strip(),
        "allowIntrospection": bool(allow_introspection),
    }

    try:
        response = requests.post(
            f"{base_url.rstrip('/')}/api/users/internal/sso/clients",
            json=payload,
            headers=_internal_headers(token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserSSOServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserSSOServiceError(
            _extract_error_message(response, "Не удалось создать SSO клиента"),
            status_code=response.status_code,
        )

    try:
        data = response.json()
    except ValueError as exc:
        raise UserSSOServiceError("user-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(data, dict):
        raise UserSSOServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return data


def update_sso_client(
    base_url: str,
    internal_token: str | None,
    client_id: str,
    *,
    active: bool | None = None,
    display_name: str | None = None,
    description: str | None = None,
    allow_introspection: bool | None = None,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)
    payload: dict[str, Any] = {}
    if active is not None:
        payload["active"] = bool(active)
    if display_name is not None:
        payload["displayName"] = str(display_name).strip()
    if description is not None:
        payload["description"] = str(description).strip()
    if allow_introspection is not None:
        payload["allowIntrospection"] = bool(allow_introspection)

    try:
        response = requests.put(
            f"{base_url.rstrip('/')}/api/users/internal/sso/clients/{requests.utils.quote(client_id, safe='')}",
            json=payload,
            headers=_internal_headers(token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserSSOServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserSSOServiceError(
            _extract_error_message(response, "Не удалось обновить SSO клиента"),
            status_code=response.status_code,
        )

    try:
        data = response.json()
    except ValueError as exc:
        raise UserSSOServiceError("user-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(data, dict):
        raise UserSSOServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return data


def rotate_sso_client_secret(
    base_url: str,
    internal_token: str | None,
    client_id: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)

    try:
        response = requests.post(
            f"{base_url.rstrip('/')}/api/users/internal/sso/clients/{requests.utils.quote(client_id, safe='')}/rotate-secret",
            headers=_internal_headers(token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserSSOServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if not response.ok:
        raise UserSSOServiceError(
            _extract_error_message(response, "Не удалось ротировать секрет SSO клиента"),
            status_code=response.status_code,
        )

    try:
        data = response.json()
    except ValueError as exc:
        raise UserSSOServiceError("user-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(data, dict):
        raise UserSSOServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return data


def delete_sso_client(
    base_url: str,
    internal_token: str | None,
    client_id: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    token = _required_token(internal_token)

    try:
        response = requests.delete(
            f"{base_url.rstrip('/')}/api/users/internal/sso/clients/{requests.utils.quote(client_id, safe='')}",
            headers=_internal_headers(token, admin_headers),
            timeout=12,
        )
    except requests.RequestException as exc:
        raise UserSSOServiceError(f"user-service недоступен: {exc}", status_code=502) from exc

    if response.status_code == 204:
        return {"deleted": True, "clientId": client_id}
    if not response.ok:
        raise UserSSOServiceError(
            _extract_error_message(response, "Не удалось удалить SSO клиента"),
            status_code=response.status_code,
        )

    try:
        data = response.json()
    except ValueError:
        return {"deleted": True, "clientId": client_id}
    if not isinstance(data, dict):
        raise UserSSOServiceError("user-service вернул неожиданный формат ответа", status_code=502)
    return data


__all__ = [
    "UserSSOServiceError",
    "fetch_sso_metadata",
    "list_sso_clients",
    "create_sso_client",
    "update_sso_client",
    "rotate_sso_client_secret",
    "delete_sso_client",
]
