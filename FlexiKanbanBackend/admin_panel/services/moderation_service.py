"""Integration with moderation-service admin API."""

from __future__ import annotations

from typing import Any
from urllib.parse import quote, urlsplit, urlunsplit

import requests


class ModerationServiceError(RuntimeError):
    """Raised when moderation-service returns an error."""

    def __init__(self, message: str, status_code: int = 502) -> None:
        super().__init__(message)
        self.status_code = status_code


def _required_admin_key(admin_key: str | None) -> str:
    key = (admin_key or "").strip()
    if not key:
        raise ModerationServiceError("MODERATION_ADMIN_API_KEY/ADMIN_API_KEY не настроен", status_code=503)
    return key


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
        variants.extend(["moderation-service", "flexikanban-moderation-service"])

    urls = [url]
    for variant in variants:
        if not variant or variant == host:
            continue
        netloc = parsed.netloc.replace(host, variant, 1)
        candidate = urlunsplit((parsed.scheme, netloc, parsed.path, parsed.query, parsed.fragment))
        if candidate not in urls:
            urls.append(candidate)
    return urls


def _extract_error_message(response: requests.Response) -> str:
    message = f"moderation-service returned {response.status_code}"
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


def _request_json(method: str, url: str, *, admin_key: str, timeout: int = 12, **kwargs: Any) -> dict[str, Any]:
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
        raise ModerationServiceError(f"moderation-service недоступен: {details}", status_code=502)

    if not response.ok:
        raise ModerationServiceError(_extract_error_message(response), status_code=response.status_code)

    try:
        payload = response.json()
    except ValueError as exc:
        raise ModerationServiceError("moderation-service вернул невалидный JSON", status_code=502) from exc
    if not isinstance(payload, dict):
        raise ModerationServiceError("moderation-service вернул неожиданный формат ответа", status_code=502)
    return payload


def _admin_request_headers(admin_key: str, admin_headers: dict[str, str] | None, *, include_json: bool = False) -> dict[str, str]:
    headers = {"Accept": "application/json", "X-Admin-Key": admin_key}
    if include_json:
        headers["Content-Type"] = "application/json"
    if admin_headers:
        headers.update(admin_headers)
    return headers


def list_terms(
    base_url: str,
    admin_key: str | None,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    key = _required_admin_key(admin_key)
    return _request_json(
        "GET",
        f"{base_url.rstrip('/')}/admin/lexicon",
        admin_key=key,
        headers=_admin_request_headers(key, admin_headers),
    )


def upsert_term(
    base_url: str,
    admin_key: str | None,
    term: str,
    severity: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    key = _required_admin_key(admin_key)
    return _request_json(
        "POST",
        f"{base_url.rstrip('/')}/admin/lexicon",
        admin_key=key,
        json={"term": term, "severity": severity},
        headers=_admin_request_headers(key, admin_headers, include_json=True),
    )


def delete_term(
    base_url: str,
    admin_key: str | None,
    normalized: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    key = _required_admin_key(admin_key)
    encoded = quote(normalized.strip(), safe="")
    return _request_json(
        "DELETE",
        f"{base_url.rstrip('/')}/admin/lexicon/{encoded}",
        admin_key=key,
        headers=_admin_request_headers(key, admin_headers),
    )


def list_states(
    base_url: str,
    admin_key: str | None,
    *,
    limit: int = 200,
    only_blurred: bool = True,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    key = _required_admin_key(admin_key)
    params = {
        "limit": str(limit),
        "only_blurred": "true" if only_blurred else "false",
    }
    return _request_json(
        "GET",
        f"{base_url.rstrip('/')}/admin/states",
        admin_key=key,
        params=params,
        headers=_admin_request_headers(key, admin_headers),
    )


def list_images(
    base_url: str,
    admin_key: str | None,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    key = _required_admin_key(admin_key)
    return _request_json(
        "GET",
        f"{base_url.rstrip('/')}/admin/images",
        admin_key=key,
        headers=_admin_request_headers(key, admin_headers),
    )


def upsert_image(
    base_url: str,
    admin_key: str | None,
    hash_value: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    key = _required_admin_key(admin_key)
    return _request_json(
        "POST",
        f"{base_url.rstrip('/')}/admin/image",
        admin_key=key,
        json={"hash": hash_value},
        headers=_admin_request_headers(key, admin_headers, include_json=True),
    )


def upsert_image_file(
    base_url: str,
    admin_key: str | None,
    *,
    filename: str,
    content_type: str,
    data: bytes,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    key = _required_admin_key(admin_key)
    return _request_json(
        "POST",
        f"{base_url.rstrip('/')}/admin/image",
        admin_key=key,
        files={"file": (filename or "image", data, content_type or "application/octet-stream")},
        headers=_admin_request_headers(key, admin_headers),
    )


def delete_image(
    base_url: str,
    admin_key: str | None,
    hash_value: str,
    *,
    admin_headers: dict[str, str] | None = None,
) -> dict[str, Any]:
    key = _required_admin_key(admin_key)
    encoded = quote(hash_value.strip(), safe="")
    return _request_json(
        "DELETE",
        f"{base_url.rstrip('/')}/admin/image/{encoded}",
        admin_key=key,
        headers=_admin_request_headers(key, admin_headers),
    )


__all__ = [
    "ModerationServiceError",
    "list_terms",
    "upsert_term",
    "delete_term",
    "list_states",
    "list_images",
    "upsert_image",
    "upsert_image_file",
    "delete_image",
]
