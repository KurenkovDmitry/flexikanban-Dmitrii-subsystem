"""User-level project insights for admin panel."""

from __future__ import annotations

from typing import Any

import requests


class ProjectInsightsError(RuntimeError):
    pass


def list_user_projects(
    base_url: str,
    user_id: str,
    access_token: str | None = None,
    internal_token: str | None = None,
    admin_headers: dict[str, str] | None = None,
) -> list[dict[str, Any]]:
    headers: dict[str, str] = {"Accept": "application/json"}
    bearer = (access_token or "").strip()
    trusted_token = (internal_token or "").strip()

    if bearer:
        headers["Authorization"] = f"Bearer {bearer}"
    elif trusted_token:
        headers["X-Internal-Token"] = trusted_token
        headers["X-User-Id"] = user_id
        if admin_headers:
            headers.update(admin_headers)
    else:
        raise ProjectInsightsError("Не настроена авторизация доступа к project-service")

    response = requests.get(
        f"{base_url.rstrip('/')}/projects",
        headers=headers,
        timeout=15,
    )
    if response.status_code >= 400:
        message = f"project-service returned {response.status_code}"
        try:
            payload = response.json()
            if isinstance(payload, dict):
                detail = payload.get("error") or payload.get("message")
                if detail:
                    message = str(detail)
        except ValueError:
            pass
        raise ProjectInsightsError(message)

    payload = response.json()
    if not isinstance(payload, dict):
        raise ProjectInsightsError("invalid response from project-service")

    projects = payload.get("projects")
    if not isinstance(projects, list):
        return []
    result: list[dict[str, Any]] = []
    for item in projects:
        if not isinstance(item, dict):
            continue
        result.append(
            {
                "id": item.get("id"),
                "title": item.get("title"),
                "favorite": item.get("favorite"),
                "isDeleted": item.get("isDeleted"),
                "createdAt": item.get("createdAt"),
            }
        )
    return result
