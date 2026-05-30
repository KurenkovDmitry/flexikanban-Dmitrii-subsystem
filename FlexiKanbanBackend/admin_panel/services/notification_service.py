"""Integration with notification-service admin grid API."""

from __future__ import annotations

from typing import Any
from urllib.parse import urlsplit, urlunsplit

import requests


class NotificationServiceError(RuntimeError):
    """Raised when notification-service returns an error."""


def _build_alternate_urls(url: str) -> list[str]:
    """Собрать запасные URL для случаев, когда service-name не резолвится."""

    parsed = urlsplit(url)
    host = parsed.hostname
    if not host:
        return [url]

    variants: list[str] = []
    if host.startswith("flexikanban-"):
        variants.append(host.removeprefix("flexikanban-"))
    else:
        variants.append(f"flexikanban-{host}")

    # Для запуска админки вне Docker-сети пробуем host/localhost.
    variants.extend(["host.docker.internal", "localhost", "127.0.0.1"])
    if host in {"localhost", "127.0.0.1", "host.docker.internal"}:
        variants.extend(["notification-service", "flexikanban-notification-service"])

    urls = [url]
    for variant in variants:
        if not variant or variant == host:
            continue
        netloc = parsed.netloc.replace(host, variant, 1)
        candidate = urlunsplit((parsed.scheme, netloc, parsed.path, parsed.query, parsed.fragment))
        if candidate not in urls:
            urls.append(candidate)
    return urls


def _headers(admin_token: str | None, extra_headers: dict[str, str] | None = None) -> dict[str, str]:
    headers = {"Accept": "application/json"}
    if admin_token:
        headers["X-Admin-Token"] = admin_token
    if extra_headers:
        headers.update(extra_headers)
    return headers


def _raise_if_error(response: requests.Response) -> None:
    if response.ok:
        return
    message = f"notification-service returned {response.status_code}"
    try:
        payload = response.json()
        detail = payload.get("detail") or payload.get("error")
        if detail:
            message = str(detail)
    except ValueError:
        raw = response.text.strip()
        if raw:
            message = raw[:300]
    raise NotificationServiceError(message)


def _request_json(method: str, url: str, *, timeout: int = 12, **kwargs: Any) -> dict[str, Any]:
    response = None
    errors: list[str] = []
    for candidate in _build_alternate_urls(url):
        try:
            response = requests.request(method, candidate, timeout=timeout, **kwargs)
            break
        except requests.RequestException as exc:
            errors.append(f"{candidate}: {exc}")

    if response is None:
        details = "; ".join(errors[:3]) if errors else url
        raise NotificationServiceError(f"notification-service недоступен: {details}")

    _raise_if_error(response)

    try:
        return response.json()
    except ValueError as exc:
        raise NotificationServiceError("notification-service вернул невалидный JSON") from exc


def list_grid(base_url: str, admin_token: str | None, *, admin_headers: dict[str, str] | None = None) -> dict[str, Any]:
    return _request_json(
        "GET",
        f"{base_url.rstrip('/')}/api/notifications/admin/grid",
        headers=_headers(admin_token, admin_headers),
    )


def create_slot(
    base_url: str,
    admin_token: str | None,
    payload: dict[str, Any],
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    return _request_json(
        "POST",
        f"{base_url.rstrip('/')}/api/notifications/admin/grid",
        json=payload,
        headers={**_headers(admin_token, admin_headers), "Content-Type": "application/json"},
    )


def update_slot(
    base_url: str,
    admin_token: str | None,
    slot_id: str,
    payload: dict[str, Any],
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    return _request_json(
        "PUT",
        f"{base_url.rstrip('/')}/api/notifications/admin/grid/{slot_id}",
        json=payload,
        headers={**_headers(admin_token, admin_headers), "Content-Type": "application/json"},
    )


def delete_slot(
    base_url: str,
    admin_token: str | None,
    slot_id: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    return _request_json(
        "DELETE",
        f"{base_url.rstrip('/')}/api/notifications/admin/grid/{slot_id}",
        headers=_headers(admin_token, admin_headers),
    )


def send_marketing(
    base_url: str,
    admin_token: str | None,
    recipients: list[str],
    subject: str,
    body: str,
    key: str | None = None,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    payload: dict[str, Any] = {
        "recipients": recipients,
        "subject": subject,
        "body": body,
    }
    if key:
        payload["key"] = key

    return _request_json(
        "POST",
        f"{base_url.rstrip('/')}/api/notifications/admin/marketing/send",
        json=payload,
        headers={**_headers(admin_token, admin_headers), "Content-Type": "application/json"},
        timeout=30,
    )


def create_notice(
    base_url: str,
    admin_token: str | None,
    user_id: str,
    notice_type: str,
    title: str,
    message: str,
    payload: dict[str, Any] | None = None,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    return _request_json(
        "POST",
        f"{base_url.rstrip('/')}/api/notifications/admin/notices",
        json={
            "user_id": user_id,
            "notice_type": notice_type,
            "title": title,
            "message": message,
            "payload": payload or {},
        },
        headers={**_headers(admin_token, admin_headers), "Content-Type": "application/json"},
    )
