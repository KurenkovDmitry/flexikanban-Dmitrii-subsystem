"""Priority email delivery through email-service Kafka endpoint."""

from __future__ import annotations

from typing import Any
from urllib.parse import urlsplit, urlunsplit

import requests


class PriorityEmailServiceError(RuntimeError):
    """Raised when email-service priority delivery fails."""

    def __init__(self, message: str, status_code: int = 502) -> None:
        super().__init__(message)
        self.status_code = status_code


def _build_alternate_urls(url: str) -> list[str]:
    parsed = urlsplit(url)
    host = parsed.hostname
    if not host:
        return [url]

    variants: list[str] = []
    if host.startswith("flexikanban-"):
        variants.append(host.removeprefix("flexikanban-"))
    else:
        variants.append(f"flexikanban-{host}")

    variants.extend(["host.docker.internal", "localhost", "127.0.0.1"])
    if host in {"localhost", "127.0.0.1", "host.docker.internal"}:
        variants.extend(["email-service", "flexikanban-email-service"])

    urls = [url]
    for variant in variants:
        if not variant or variant == host:
            continue
        netloc = parsed.netloc.replace(host, variant, 1)
        candidate = urlunsplit((parsed.scheme, netloc, parsed.path, parsed.query, parsed.fragment))
        if candidate not in urls:
            urls.append(candidate)
    return urls


def _extract_error(response: requests.Response) -> str:
    message = f"email-service returned {response.status_code}"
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


def _build_headers(access_token: str | None) -> dict[str, str]:
    headers = {
        "Accept": "application/json",
        "Content-Type": "application/json",
    }
    bearer = str(access_token or "").strip()
    if bearer:
        headers["Authorization"] = f"Bearer {bearer}"
    return headers


def _post_json(url: str, payload: dict[str, Any], access_token: str | None = None) -> dict[str, Any]:
    response = None
    errors: list[str] = []
    headers = _build_headers(access_token)
    for candidate in _build_alternate_urls(url):
        try:
            response = requests.post(
                candidate,
                json=payload,
                headers=headers,
                timeout=15,
            )
            break
        except requests.RequestException as exc:
            errors.append(f"{candidate}: {exc}")

    if response is None:
        details = "; ".join(errors[:3]) if errors else url
        raise PriorityEmailServiceError(f"email-service недоступен: {details}")
    if not response.ok:
        raise PriorityEmailServiceError(_extract_error(response), status_code=response.status_code)
    try:
        data = response.json()
    except ValueError as exc:
        raise PriorityEmailServiceError("email-service вернул невалидный JSON") from exc
    if not isinstance(data, dict):
        raise PriorityEmailServiceError("email-service вернул неожиданный формат ответа")
    return data


def send_priority_email(
    base_url: str,
    recipient: str,
    subject: str,
    body: str,
    access_token: str | None = None,
) -> dict[str, Any]:
    candidate = (recipient or "").strip().lower()
    if not candidate:
        raise PriorityEmailServiceError("email получателя обязателен", status_code=400)
    if not subject.strip():
        raise PriorityEmailServiceError("subject обязателен", status_code=400)
    if not body.strip():
        raise PriorityEmailServiceError("body обязателен", status_code=400)

    return _post_json(
        f"{base_url.rstrip('/')}/api/email/priority/send",
        {
            "to": candidate,
            "subject": subject.strip(),
            "body": body,
        },
        access_token=access_token,
    )


__all__ = ["PriorityEmailServiceError", "send_priority_email"]
