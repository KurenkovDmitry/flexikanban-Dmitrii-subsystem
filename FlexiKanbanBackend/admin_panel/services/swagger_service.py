"""Helpers to fetch Swagger/OpenAPI specs from internal services."""

from __future__ import annotations

import json
from typing import Iterable, Tuple
from urllib.parse import urljoin, urlsplit, urlunsplit

import requests

DEFAULT_TIMEOUT = 10.0
HOP_BY_HOP_HEADERS = {
    "connection",
    "keep-alive",
    "proxy-authenticate",
    "proxy-authorization",
    "te",
    "trailers",
    "transfer-encoding",
    "upgrade",
}


class SwaggerSpecError(RuntimeError):
    """Raised when a Swagger/OpenAPI specification cannot be fetched."""


def _build_alternate_spec_urls(url: str) -> list[str]:
    """Сформировать запасные URL спецификации при проблемах DNS в Docker."""

    parsed = urlsplit(url)
    host = parsed.hostname
    if not host:
        return [url]

    variants: list[str] = []
    if host.startswith("flexikanban-"):
        variants.append(host.removeprefix("flexikanban-"))
    else:
        variants.append(f"flexikanban-{host}")

    # Для запуска админки вне Docker-сети пробуем адреса хоста.
    variants.extend(["host.docker.internal", "localhost", "127.0.0.1"])
    if host in {"localhost", "127.0.0.1", "host.docker.internal"}:
        variants.extend(
            [
                "user-service",
                "email-service",
                "project-service",
                "chat-service",
                "notification-service",
            ]
        )

    urls = [url]
    for variant in variants:
        if not variant or variant == host:
            continue
        netloc = parsed.netloc.replace(host, variant, 1)
        candidate = urlunsplit((parsed.scheme, netloc, parsed.path, parsed.query, parsed.fragment))
        if candidate not in urls:
            urls.append(candidate)
    return urls


def _rewrite_spec_urls(payload: bytes, public_base: str, content_type: str) -> bytes:
    """Normalize servers/host to point to public_base."""

    if "json" not in content_type.lower():
        return payload
    try:
        spec = json.loads(payload)
    except json.JSONDecodeError:
        return payload

    base = public_base.rstrip("/")
    parsed_base = urlsplit(public_base)
    host = parsed_base.netloc
    base_path_prefix = parsed_base.path.rstrip("/")
    scheme = parsed_base.scheme or "http"

    if isinstance(spec, dict) and spec.get("openapi"):
        servers = spec.get("servers") or []
        normalized: list[dict] = []
        if servers:
            for server in servers:
                url = str(server.get("url") or "/")
                try:
                    parsed = urlsplit(url if "://" in url else f"http://placeholder{url}")
                    path = parsed.path or "/"
                    new_url = f"{base}{path}"
                except Exception:
                    new_url = f"{base}/"
                normalized.append({**server, "url": new_url})
        else:
            normalized.append({"url": f"{base}/"})
        spec["servers"] = normalized
    elif isinstance(spec, dict) and spec.get("swagger"):
        current_path = spec.get("basePath") or "/"
        if not str(current_path).startswith("/"):
            current_path = f"/{current_path}"
        combined_path = f"{base_path_prefix}{current_path}"
        if not combined_path.startswith("/"):
            combined_path = f"/{combined_path}"
        spec["host"] = host
        spec["basePath"] = combined_path
        spec["schemes"] = [scheme]

    try:
        return json.dumps(spec).encode("utf-8")
    except (TypeError, ValueError):
        return payload


def fetch_spec(url: str, timeout: float = DEFAULT_TIMEOUT, rewrite_base: str | None = None) -> Tuple[bytes, str]:
    """Download specification bytes and return payload + mimetype."""

    response = None
    used_url = url
    errors: list[str] = []
    for candidate in _build_alternate_spec_urls(url):
        try:
            response = requests.get(candidate, timeout=timeout)
            response.raise_for_status()
            used_url = candidate
            break
        except requests.RequestException as exc:  # pragma: no cover - network errors
            errors.append(f"{candidate}: {exc}")

    if response is None:
        joined = "; ".join(errors)
        raise SwaggerSpecError(f"не удалось загрузить спецификацию с {url}: {joined}")

    content_type = response.headers.get("Content-Type", "application/json")
    if ";" in content_type:
        content_type = content_type.split(";", 1)[0]
    content_type = content_type.strip() or "application/json"
    payload = response.content

    # Validate that payload is an OpenAPI/Swagger spec, not an error JSON/HTML.
    if "json" in content_type.lower():
        try:
            parsed = json.loads(payload)
        except json.JSONDecodeError as exc:
            raise SwaggerSpecError(f"получен невалидный JSON от {used_url}: {exc}") from exc
        if not (isinstance(parsed, dict) and (parsed.get("openapi") or parsed.get("swagger"))):
            if isinstance(parsed, dict) and parsed.get("error"):
                raise SwaggerSpecError(f"{used_url} вернул ошибку: {parsed.get('error')}")
            raise SwaggerSpecError(f"{used_url} не является OpenAPI/Swagger спецификацией")

    if rewrite_base:
        payload = _rewrite_spec_urls(payload, rewrite_base, content_type)
    return payload, content_type


def resolve_base_url(spec_url: str) -> str | None:
    """Extract scheme://host from spec URL."""

    parsed = urlsplit(spec_url)
    if not parsed.scheme or not parsed.netloc:
        return None
    return f"{parsed.scheme}://{parsed.netloc}"


def _extract_headers(source_headers: Iterable[tuple[str, str]]) -> dict[str, str]:
    headers: dict[str, str] = {}
    for key, value in source_headers:
        lowered = key.lower()
        if lowered in HOP_BY_HOP_HEADERS:
            continue
        headers[key] = value
    return headers


def prepare_forward_headers(source_headers: Iterable[tuple[str, str]]) -> dict[str, str]:
    """Filter hop-by-hop headers before proxying."""

    return _extract_headers(source_headers)


def forward_request(method: str, target_url: str, *, params=None, data=None, files=None, headers=None):
    """Proxy request to target_url."""

    try:
        resp = requests.request(
            method=method,
            url=target_url,
            params=params,
            data=data,
            files=files,
            headers=headers,
            timeout=DEFAULT_TIMEOUT,
            allow_redirects=False,
        )
    except requests.RequestException as exc:  # pragma: no cover - network errors
        raise SwaggerSpecError(f"не удалось выполнить запрос к {target_url}: {exc}") from exc

    filtered_headers = {k: v for k, v in resp.headers.items() if k.lower() not in HOP_BY_HOP_HEADERS}
    return resp.status_code, resp.content, filtered_headers


def build_target_url(base_url: str, path: str) -> str:
    base = base_url.rstrip("/") + "/"
    return urljoin(base, path)


__all__ = [
    "fetch_spec",
    "forward_request",
    "resolve_base_url",
    "build_target_url",
    "prepare_forward_headers",
    "SwaggerSpecError",
]
