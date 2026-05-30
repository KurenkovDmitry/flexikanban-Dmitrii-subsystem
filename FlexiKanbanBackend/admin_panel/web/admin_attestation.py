"""Signed admin-panel request attestation for downstream internal REST calls."""

from __future__ import annotations

import hashlib
import hmac
import time


ADMIN_PANEL_SOURCE = "admin-panel"
HEADER_SOURCE = "X-Admin-Panel"
HEADER_EMAIL = "X-Admin-Panel-Email"
HEADER_ROLE = "X-Admin-Panel-Role"
HEADER_TIMESTAMP = "X-Admin-Panel-Timestamp"
HEADER_SIGNATURE = "X-Admin-Panel-Signature"
ALLOWED_ROLES = {"admin", "owner"}


class AdminAttestationError(RuntimeError):
    """Raised when admin request attestation cannot be produced."""

    def __init__(self, message: str, status_code: int = 503) -> None:
        super().__init__(message)
        self.status_code = status_code


def _normalize_email(email: str | None) -> str:
    return str(email or "").strip().lower()


def _normalize_role(role: str | None) -> str:
    return str(role or "").strip().lower()


def _payload(email: str, role: str, timestamp: str) -> str:
    return "\n".join((ADMIN_PANEL_SOURCE, email, role, timestamp))


def build_admin_attestation_headers(
    signing_secret: str | None,
    admin_email: str | None,
    admin_role: str | None,
    *,
    now: int | None = None,
) -> dict[str, str]:
    secret = str(signing_secret or "").strip()
    if not secret:
        raise AdminAttestationError("ADMIN_PANEL_REQUEST_SIGNING_SECRET не настроен", status_code=503)

    email = _normalize_email(admin_email)
    if not email:
        raise AdminAttestationError("В сессии админки отсутствует email администратора", status_code=401)

    role = _normalize_role(admin_role)
    if role not in ALLOWED_ROLES:
        raise AdminAttestationError("В сессии админки отсутствует подтверждённая роль admin/owner", status_code=403)

    timestamp = str(int(time.time() if now is None else now))
    signature = hmac.new(
        secret.encode("utf-8"),
        _payload(email, role, timestamp).encode("utf-8"),
        hashlib.sha256,
    ).hexdigest()
    return {
        HEADER_SOURCE: ADMIN_PANEL_SOURCE,
        HEADER_EMAIL: email,
        HEADER_ROLE: role,
        HEADER_TIMESTAMP: timestamp,
        HEADER_SIGNATURE: signature,
    }


__all__ = [
    "ADMIN_PANEL_SOURCE",
    "HEADER_SOURCE",
    "HEADER_EMAIL",
    "HEADER_ROLE",
    "HEADER_TIMESTAMP",
    "HEADER_SIGNATURE",
    "AdminAttestationError",
    "build_admin_attestation_headers",
]
