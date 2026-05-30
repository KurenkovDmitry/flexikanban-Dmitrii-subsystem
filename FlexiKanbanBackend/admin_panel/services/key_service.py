"""Wrapper around api-generator internal key endpoints."""

from __future__ import annotations

from typing import Any, Dict, Iterable, List, Tuple

from urllib.parse import quote

import requests


def _request(method: str, url: str, *, token: str, extra_headers: dict[str, str] | None = None, **kwargs) -> requests.Response:
    """Execute a request with shared headers and wrap network errors."""

    try:
        return requests.request(
            method,
            url,
            headers={"X-Admin-Token": token, **(extra_headers or {})},
            timeout=5,
            **kwargs,
        )
    except requests.RequestException as exc:  # network/timeout DNS etc.
        raise KeyServiceError("api-generator недоступен") from exc


class KeyServiceError(RuntimeError):
    """Typed error for key management helpers."""


def _normalise_keys(raw_keys: Iterable[Any]) -> List[str]:
    seen: set[str] = set()
    normalised: List[str] = []
    for item in raw_keys:
        key = str(item).strip()
        if not key or key in seen:
            continue
        seen.add(key)
        normalised.append(key)
    return normalised


def _fetch_status(
    base_url: str,
    token: str,
    provider: str,
    extra_headers: dict[str, str] | None = None,
) -> Tuple[Dict[str, Any] | None, str | None]:
    """Fetch live pool status for a provider without failing the main flow."""

    try:
        response = _request("GET", f"{base_url}/status/{provider}", token=token, extra_headers=extra_headers)
    except KeyServiceError as exc:
        return None, str(exc)

    try:
        payload = response.json()
    except ValueError:
        return None, "Некорректный ответ статуса"

    if not response.ok:
        return None, payload.get("error", "Статус недоступен")
    return payload, None


def load_keys(base_url: str, token: str, extra_headers: dict[str, str] | None = None) -> Dict[str, Any]:
    """Получить список "стоковых" ключей и их текущее состояние."""

    response = _request("GET", f"{base_url}/internal/keys", token=token, extra_headers=extra_headers)
    try:
        payload = response.json()
    except ValueError as exc:
        raise KeyServiceError("Не удалось распарсить ответ от api-generator") from exc

    if not response.ok:
        raise KeyServiceError(payload.get("error", "Unknown error"))
    if not isinstance(payload, dict):
        raise KeyServiceError("api-generator вернул неожиданный формат ключей")

    raw_section = payload.get("raw", {}) if isinstance(payload.get("raw"), dict) else {}
    records_section = (
        payload.get("records", {}) if isinstance(payload.get("records"), dict) else {}
    )
    store_section = payload.get("store", {})
    store_info: Dict[str, Any] = {}
    if isinstance(store_section, dict):
        revision = store_section.get("revision")
        updated_at = store_section.get("updated_at")
        if revision is not None:
            try:
                store_info["revision"] = int(revision)
            except (TypeError, ValueError):
                store_info["revision"] = revision
        if updated_at:
            store_info["updated_at"] = str(updated_at)

    normalised_raw: Dict[str, List[str]] = {}
    for provider, value in raw_section.items():
        raw_keys = value if isinstance(value, list) else []
        normalised_raw[provider] = _normalise_keys(raw_keys)

    providers: List[Dict[str, Any]] = []

    provider_names = sorted(set(normalised_raw.keys()) | set(records_section.keys()))

    for provider in provider_names:
        raw_keys = normalised_raw.get(provider, [])
        record_entries = records_section.get(provider, [])
        meta_by_key: Dict[str, Dict[str, Any]] = {}
        if isinstance(record_entries, list):
            for entry in record_entries:
                if not isinstance(entry, dict):
                    continue
                key_value = str(entry.get("value", "")).strip()
                if not key_value:
                    continue
                meta_by_key[key_value] = {
                    "created_at": entry.get("created_at"),
                    "updated_at": entry.get("updated_at"),
                    "origin": entry.get("origin", "db"),
                }

        status_payload, status_error = _fetch_status(base_url, token, provider, extra_headers)
        active = set(status_payload.get("active", [])) if status_payload else set()
        disabled = set(status_payload.get("disabled", [])) if status_payload else set()
        failures_raw = status_payload.get("failures", {}) if status_payload else {}
        calls_raw = status_payload.get("calls", {}) if status_payload else {}
        pool_known_keys = set(active) | set(disabled) | set(failures_raw.keys()) | set(calls_raw.keys())
        failures: Dict[str, int] = {}
        for key, amount in failures_raw.items():
            try:
                failures[key] = int(amount)
            except (TypeError, ValueError):
                failures[key] = 0

        combined_keys = list(raw_keys)
        for key in meta_by_key.keys():
            if key not in combined_keys:
                combined_keys.append(key)
        for key in sorted(pool_known_keys):
            if key not in combined_keys:
                combined_keys.append(key)

        stats = {
            "total": len(combined_keys),
            "active": 0,
            "disabled": 0,
            "missing": 0,
            "unknown": 0,
            "external": sum(1 for key in combined_keys if key not in raw_keys),
        }
        key_entries: List[Dict[str, Any]] = []
        for key in combined_keys:
            if not status_payload:
                status = "unknown"
            elif key in active:
                status = "active"
            elif key in disabled:
                status = "disabled"
            elif key not in raw_keys:
                status = "missing"
            else:
                status = "missing"
            stats[status] = stats.get(status, 0) + 1
            calls_value = calls_raw.get(key, 0) if calls_raw else 0
            try:
                calls = int(calls_value)
            except (TypeError, ValueError):
                calls = 0
            meta = meta_by_key.get(key, {})
            key_entries.append(
                {
                    "value": key,
                    "status": status,
                    "failures": failures.get(key, 0),
                    "calls": calls,
                    "origin": meta.get("origin") or ("store" if key in raw_keys else "pool"),
                    "created_at": meta.get("created_at"),
                    "updated_at": meta.get("updated_at"),
                }
            )

        provider_entry: Dict[str, Any] = {
            "name": provider,
            "keys": key_entries,
            "stats": stats,
        }
        if status_error:
            provider_entry["error"] = status_error
        if status_payload and "total_requests" in status_payload:
            provider_entry["total_requests"] = int(status_payload["total_requests"])
        providers.append(provider_entry)

    return {
        "providers": providers,
        "raw": normalised_raw,
        "records": records_section,
        "store": store_info,
    }


def save_keys(
    base_url: str,
    token: str,
    data: Dict[str, Any],
    extra_headers: dict[str, str] | None = None,
) -> Dict[str, Any]:
    """Сохранить ключи и вернуть обновлённое состояние пулов."""

    response = _request("PUT", f"{base_url}/internal/keys", token=token, extra_headers=extra_headers, json=data)
    try:
        payload = response.json()
    except ValueError as exc:
        raise KeyServiceError("Не удалось распарсить ответ от api-generator") from exc

    if not response.ok:
        raise KeyServiceError(payload.get("error", "Unknown error"))
    return load_keys(base_url, token, extra_headers)


def fetch_key_detail(
    base_url: str,
    token: str,
    provider: str,
    key: str,
    extra_headers: dict[str, str] | None = None,
) -> Dict[str, Any]:
    """Получить подробную информацию по конкретному ключу."""

    safe_key = quote(key, safe="")
    response = _request(
        "GET",
        f"{base_url}/internal/keys/{provider}/{safe_key}",
        token=token,
        extra_headers=extra_headers,
    )
    try:
        payload = response.json()
    except ValueError:
        payload = {}

    if not response.ok:
        raise KeyServiceError(payload.get("error", "Не удалось получить детали ключа"))
    if not isinstance(payload, dict):
        raise KeyServiceError("api-generator вернул неожиданный формат деталей")

    record = payload.get("record") if isinstance(payload.get("record"), dict) else None
    status = payload.get("status") if isinstance(payload.get("status"), dict) else {}
    store = payload.get("store") if isinstance(payload.get("store"), dict) else {}
    if not record:
        raise KeyServiceError("Данные ключа отсутствуют")
    return {"record": record, "status": status, "store": store}


def enable_key(
    base_url: str,
    token: str,
    provider: str,
    key: str,
    extra_headers: dict[str, str] | None = None,
) -> Dict[str, Any]:
    """Принудительно включить ключ и вернуть обновлённое состояние."""

    safe_key = quote(key, safe="")
    response = _request(
        "POST",
        f"{base_url}/status/{provider}/{safe_key}/enable",
        token=token,
        extra_headers=extra_headers,
    )
    try:
        payload = response.json()
    except ValueError:
        payload = {}

    if not response.ok:
        raise KeyServiceError(payload.get("error", "Не удалось включить ключ"))
    return load_keys(base_url, token, extra_headers)


def disable_key(
    base_url: str,
    token: str,
    provider: str,
    key: str,
    extra_headers: dict[str, str] | None = None,
) -> Dict[str, Any]:
    """Принудительно выключить ключ и вернуть обновлённое состояние."""

    safe_key = quote(key, safe="")
    response = _request(
        "POST",
        f"{base_url}/status/{provider}/{safe_key}/disable",
        token=token,
        extra_headers=extra_headers,
    )
    try:
        payload = response.json()
    except ValueError:
        payload = {}

    if not response.ok:
        raise KeyServiceError(payload.get("error", "Не удалось выключить ключ"))
    return load_keys(base_url, token, extra_headers)


__all__ = [
    "load_keys",
    "save_keys",
    "fetch_key_detail",
    "enable_key",
    "disable_key",
    "KeyServiceError",
]
