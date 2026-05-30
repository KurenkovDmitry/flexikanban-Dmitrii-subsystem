"""Authentication bridge to user-service."""

from __future__ import annotations

from typing import Any

import requests


class UserAuthError(RuntimeError):
    def __init__(self, message: str, status_code: int = 500):
        super().__init__(message)
        self.status_code = status_code


def _extract_message(response: requests.Response, fallback: str) -> str:
    try:
        payload = response.json()
        if isinstance(payload, dict):
            detail = payload.get("error") or payload.get("message") or payload.get("detail")
            if detail:
                return str(detail)
    except ValueError:
        pass
    return fallback


def login(base_url: str, email: str, password: str) -> str:
    response = requests.post(
        f"{base_url.rstrip('/')}/api/users/auth/login",
        json={"email": email, "password": password},
        timeout=12,
    )
    if response.status_code >= 400:
        message = _extract_message(response, "Не удалось выполнить вход через user-service")
        raise UserAuthError(message, response.status_code)

    payload = response.json()
    access_token = str(payload.get("accessToken", "")).strip()
    if access_token == "":
        raise UserAuthError("user-service не вернул accessToken", 502)
    return access_token


def fetch_profile(base_url: str, access_token: str) -> dict[str, Any]:
    response = requests.get(
        f"{base_url.rstrip('/')}/api/users/profile/me",
        headers={"Authorization": f"Bearer {access_token}"},
        timeout=12,
    )
    if response.status_code >= 400:
        message = _extract_message(response, "Не удалось получить профиль из user-service")
        raise UserAuthError(message, response.status_code)
    data = response.json()
    if not isinstance(data, dict):
        raise UserAuthError("Некорректный ответ user-service profile/me", 502)
    return data


def rotate_password(base_url: str, access_token: str, new_password: str) -> None:
    response = requests.put(
        f"{base_url.rstrip('/')}/api/users/profile/update",
        json={"password": new_password},
        headers={
            "Authorization": f"Bearer {access_token}",
            "Content-Type": "application/json",
        },
        timeout=12,
    )
    if response.status_code >= 400:
        message = _extract_message(response, "Не удалось обновить пароль в user-service")
        raise UserAuthError(message, response.status_code)

    try:
        payload = response.json()
    except ValueError:
        return
    if isinstance(payload, dict) and payload.get("success") is False:
        raise UserAuthError(str(payload.get("message") or "Не удалось обновить пароль"), 400)


def list_marketing_subscribers(
    base_url: str,
    internal_token: str | None,
    *,
    admin_headers: dict[str, str] | None = None,
) -> list[str]:
    token = (internal_token or "").strip()
    if token == "":
        raise UserAuthError("USER_INTERNAL_API_TOKEN не настроен", 503)

    response = requests.get(
        f"{base_url.rstrip('/')}/api/users/internal/marketing-subscribers",
        headers={"X-Internal-Token": token, **(admin_headers or {})},
        timeout=15,
    )
    if response.status_code >= 400:
        message = _extract_message(response, "Не удалось получить список подписчиков")
        raise UserAuthError(message, response.status_code)

    payload = response.json()
    emails_raw = payload.get("emails") if isinstance(payload, dict) else None
    if not isinstance(emails_raw, list):
        return []

    result: list[str] = []
    seen: set[str] = set()
    for item in emails_raw:
        email = str(item).strip().lower()
        if not email or email in seen:
            continue
        seen.add(email)
        result.append(email)
    return result
