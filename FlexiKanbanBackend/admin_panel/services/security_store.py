"""Persistent storage for admin-panel state in dedicated PostgreSQL."""

from __future__ import annotations

from contextlib import contextmanager
from datetime import datetime, timedelta, timezone
from typing import Any, Iterator, Optional
from uuid import UUID, uuid4

import psycopg
from psycopg.rows import dict_row

USER_ACCESS_CHANNELS = {"email", "notification"}
USER_ACCESS_SCOPES = {"insights", "simulate", "delete"}


@contextmanager
def _conn(dsn: str) -> Iterator[psycopg.Connection]:
    conn = psycopg.connect(dsn, row_factory=dict_row)
    try:
        yield conn
        conn.commit()
    except Exception:
        conn.rollback()
        raise
    finally:
        conn.close()


def initialize(dsn: str, owner_allowed_ips: tuple[str, ...]) -> None:
    with _conn(dsn) as conn:
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS owner_ip_allowlist (
                ip TEXT PRIMARY KEY,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS admin_password_policy (
                email TEXT PRIMARY KEY,
                changed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS admin_db_access_policy (
                role TEXT PRIMARY KEY,
                access_level TEXT NOT NULL,
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS user_access_requests (
                id UUID PRIMARY KEY,
                user_id UUID NOT NULL,
                requested_by TEXT NOT NULL,
                reason TEXT,
                token UUID NOT NULL UNIQUE,
                status TEXT NOT NULL,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                decided_at TIMESTAMPTZ,
                expires_at TIMESTAMPTZ NOT NULL
            )
            """
        )
        conn.execute(
            """
            ALTER TABLE user_access_requests
            ADD COLUMN IF NOT EXISTS delivery_channel TEXT NOT NULL DEFAULT 'email'
            """
        )
        conn.execute(
            """
            ALTER TABLE user_access_requests
            ADD COLUMN IF NOT EXISTS access_scope TEXT NOT NULL DEFAULT 'insights'
            """
        )
        conn.execute(
            """
            ALTER TABLE user_access_requests
            ADD COLUMN IF NOT EXISTS delivery_status TEXT NOT NULL DEFAULT 'pending'
            """
        )
        conn.execute(
            """
            ALTER TABLE user_access_requests
            ADD COLUMN IF NOT EXISTS delivery_error TEXT
            """
        )
        conn.execute(
            """
            CREATE INDEX IF NOT EXISTS idx_user_access_requests_user
            ON user_access_requests(user_id, status, expires_at)
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS marketing_email_templates (
                id UUID PRIMARY KEY,
                slug TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                subject_template TEXT NOT NULL,
                body_template TEXT NOT NULL,
                created_by TEXT NOT NULL,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """
        )
        conn.execute(
            """
            ALTER TABLE marketing_email_templates
            ADD COLUMN IF NOT EXISTS builder_schema JSONB
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS marketing_campaign_log (
                id UUID PRIMARY KEY,
                template_id UUID,
                subject TEXT NOT NULL,
                body TEXT NOT NULL,
                recipients_count INTEGER NOT NULL,
                sent_count INTEGER NOT NULL,
                created_by TEXT NOT NULL,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                payload JSONB NOT NULL DEFAULT '{}'::jsonb
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS admin_session_tokens (
                session_ref UUID PRIMARY KEY,
                email TEXT NOT NULL,
                access_token TEXT NOT NULL,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                expires_at TIMESTAMPTZ NOT NULL
            )
            """
        )
        conn.execute(
            """
            CREATE INDEX IF NOT EXISTS idx_admin_session_tokens_expires_at
            ON admin_session_tokens(expires_at)
            """
        )

        for ip in owner_allowed_ips:
            candidate = ip.strip()
            if not candidate:
                continue
            conn.execute(
                """
                INSERT INTO owner_ip_allowlist (ip, created_at)
                VALUES (%s, NOW())
                ON CONFLICT (ip) DO NOTHING
                """,
                (candidate,),
            )
        conn.execute(
            """
            INSERT INTO admin_db_access_policy (role, access_level, updated_at)
            VALUES ('admin', 'write', NOW())
            ON CONFLICT (role) DO NOTHING
            """
        )


DB_ACCESS_LEVELS = {"none", "read", "write"}


def _normalize_db_access_level(access_level: str) -> str:
    candidate = (access_level or "").strip().lower()
    if candidate not in DB_ACCESS_LEVELS:
        raise ValueError("access_level must be one of: none, read, write")
    return candidate


def get_db_access_policy(dsn: str) -> dict[str, str]:
    with _conn(dsn) as conn:
        row = conn.execute(
            """
            SELECT access_level
            FROM admin_db_access_policy
            WHERE role = 'admin'
            """
        ).fetchone()
    admin_level = "write"
    if row is not None:
        candidate = str(row.get("access_level") or "").strip().lower()
        if candidate in DB_ACCESS_LEVELS:
            admin_level = candidate
    return {
        "owner": "write",
        "admin": admin_level,
    }


def set_admin_db_access_level(dsn: str, access_level: str) -> dict[str, str]:
    normalized_level = _normalize_db_access_level(access_level)
    with _conn(dsn) as conn:
        conn.execute(
            """
            INSERT INTO admin_db_access_policy (role, access_level, updated_at)
            VALUES ('admin', %s, NOW())
            ON CONFLICT (role) DO UPDATE
            SET access_level = EXCLUDED.access_level,
                updated_at = NOW()
            """,
            (normalized_level,),
        )
    return get_db_access_policy(dsn)


def upsert_session_access_token(
    dsn: str,
    session_ref: str,
    email: str,
    access_token: str,
    ttl_minutes: int = 30,
) -> None:
    safe_ref = session_ref.strip()
    safe_email = email.strip().lower()
    safe_token = access_token.strip()
    if not safe_ref or not safe_email or not safe_token:
        raise ValueError("session_ref, email and access_token are required")
    try:
        UUID(safe_ref)
    except ValueError as exc:
        raise ValueError("session_ref must be a valid UUID") from exc

    expires_at = datetime.now(timezone.utc) + timedelta(minutes=max(int(ttl_minutes), 1))
    with _conn(dsn) as conn:
        conn.execute("DELETE FROM admin_session_tokens WHERE expires_at <= NOW()")
        conn.execute(
            """
            INSERT INTO admin_session_tokens (session_ref, email, access_token, created_at, expires_at)
            VALUES (%s::uuid, %s, %s, NOW(), %s)
            ON CONFLICT (session_ref) DO UPDATE
            SET email = EXCLUDED.email,
                access_token = EXCLUDED.access_token,
                created_at = NOW(),
                expires_at = EXCLUDED.expires_at
            """,
            (safe_ref, safe_email, safe_token, expires_at),
        )


def get_session_access_token(dsn: str, session_ref: str) -> Optional[str]:
    safe_ref = session_ref.strip()
    if not safe_ref:
        return None
    try:
        UUID(safe_ref)
    except ValueError:
        return None

    with _conn(dsn) as conn:
        row = conn.execute(
            """
            SELECT access_token
            FROM admin_session_tokens
            WHERE session_ref = %s::uuid
              AND expires_at > NOW()
            """,
            (safe_ref,),
        ).fetchone()
    if row is None:
        return None
    token = str(row.get("access_token") or "").strip()
    return token or None


def delete_session_access_token(dsn: str, session_ref: str) -> None:
    safe_ref = session_ref.strip()
    if not safe_ref:
        return
    try:
        UUID(safe_ref)
    except ValueError:
        return
    with _conn(dsn) as conn:
        conn.execute("DELETE FROM admin_session_tokens WHERE session_ref = %s::uuid", (safe_ref,))


def list_owner_ips(dsn: str) -> list[str]:
    with _conn(dsn) as conn:
        rows = conn.execute("SELECT ip FROM owner_ip_allowlist ORDER BY ip").fetchall()
    return [str(row["ip"]) for row in rows]


def add_owner_ip(dsn: str, ip: str) -> None:
    candidate = ip.strip()
    if not candidate:
        raise ValueError("ip is required")
    with _conn(dsn) as conn:
        conn.execute(
            """
            INSERT INTO owner_ip_allowlist (ip, created_at)
            VALUES (%s, NOW())
            ON CONFLICT (ip) DO NOTHING
            """,
            (candidate,),
        )


def remove_owner_ip(dsn: str, ip: str) -> bool:
    candidate = ip.strip()
    if not candidate:
        return False
    with _conn(dsn) as conn:
        result = conn.execute("DELETE FROM owner_ip_allowlist WHERE ip = %s", (candidate,))
        return result.rowcount > 0


def is_owner_ip_allowed(dsn: str, ip: str) -> bool:
    candidate = ip.strip()
    with _conn(dsn) as conn:
        total_row = conn.execute("SELECT COUNT(*) AS total FROM owner_ip_allowlist").fetchone()
        if int(total_row["total"]) == 0:
            return True
        row = conn.execute("SELECT 1 FROM owner_ip_allowlist WHERE ip = %s", (candidate,)).fetchone()
        return row is not None


def mark_admin_password_changed(dsn: str, email: str) -> None:
    normalized = email.strip().lower()
    if not normalized:
        raise ValueError("email is required")
    with _conn(dsn) as conn:
        conn.execute(
            """
            INSERT INTO admin_password_policy (email, changed_at)
            VALUES (%s, NOW())
            ON CONFLICT (email) DO UPDATE SET changed_at = EXCLUDED.changed_at
            """,
            (normalized,),
        )


def is_admin_password_rotation_required(dsn: str, email: str, max_age_days: int) -> bool:
    normalized = email.strip().lower()
    if not normalized:
        return True

    with _conn(dsn) as conn:
        row = conn.execute(
            """
            SELECT changed_at
            FROM admin_password_policy
            WHERE email = %s
            """,
            (normalized,),
        ).fetchone()
    if row is None:
        return True

    changed_at = row["changed_at"]
    if changed_at is None:
        return True
    if changed_at.tzinfo is None:
        changed_at = changed_at.replace(tzinfo=timezone.utc)

    age = datetime.now(timezone.utc) - changed_at.astimezone(timezone.utc)
    return age > timedelta(days=max_age_days)


def create_user_access_request(
    dsn: str,
    user_id: str,
    requested_by: str,
    reason: str = "",
    delivery_channel: str = "email",
    access_scope: str = "insights",
    expires_hours: int = 24,
) -> dict:
    normalized_channel = _normalize_user_access_channel(delivery_channel)
    normalized_scope = _normalize_user_access_scope(access_scope)
    safe_expires_hours = _normalize_user_access_hours(expires_hours)
    request_id = str(uuid4())
    token = str(uuid4())
    expires_at = datetime.now(timezone.utc) + timedelta(hours=safe_expires_hours)

    with _conn(dsn) as conn:
        row = conn.execute(
            """
            INSERT INTO user_access_requests (
                id, user_id, requested_by, reason, token, status, created_at, expires_at,
                delivery_channel, access_scope, delivery_status, delivery_error
            )
            VALUES (%s, %s::uuid, %s, %s, %s::uuid, 'pending', NOW(), %s, %s, %s, 'pending', NULL)
            RETURNING id, user_id, requested_by, reason, token, status, created_at, decided_at, expires_at,
                      delivery_channel, access_scope, delivery_status, delivery_error
            """,
            (
                request_id,
                user_id.strip(),
                requested_by.strip().lower(),
                reason.strip(),
                token,
                expires_at,
                normalized_channel,
                normalized_scope,
            ),
        ).fetchone()
    return _row_to_dict(row)


def get_user_access_request_by_token(dsn: str, token: str) -> dict | None:
    try:
        with _conn(dsn) as conn:
            row = conn.execute(
                """
                SELECT id, user_id, requested_by, reason, token, status, created_at, decided_at, expires_at,
                       delivery_channel, access_scope, delivery_status, delivery_error
                FROM user_access_requests
                WHERE token = %s::uuid
                """,
                (token.strip(),),
            ).fetchone()
    except Exception:
        return None
    if row is None:
        return None
    return _row_to_dict(row)


def decide_user_access_request(dsn: str, token: str, approved: bool) -> dict | None:
    request_data = get_user_access_request_by_token(dsn, token)
    if request_data is None:
        return None

    now = datetime.now(timezone.utc)
    expires_at = _parse_iso(request_data.get("expires_at"))
    if expires_at is None or expires_at < now:
        new_status = "expired"
    else:
        new_status = "approved" if approved else "rejected"

    with _conn(dsn) as conn:
        row = conn.execute(
            """
            UPDATE user_access_requests
            SET status = %s,
                decided_at = NOW()
            WHERE token = %s::uuid
            RETURNING id, user_id, requested_by, reason, token, status, created_at, decided_at, expires_at,
                      delivery_channel, access_scope, delivery_status, delivery_error
            """,
            (new_status, token.strip()),
        ).fetchone()
    if row is None:
        return None
    return _row_to_dict(row)


def mark_user_access_delivery(
    dsn: str,
    request_id: str,
    delivery_status: str,
    delivery_error: str | None = None,
) -> dict | None:
    normalized_status = (delivery_status or "").strip().lower()
    if normalized_status not in {"pending", "sent", "failed"}:
        raise ValueError("delivery_status must be one of: pending, sent, failed")
    with _conn(dsn) as conn:
        row = conn.execute(
            """
            UPDATE user_access_requests
            SET delivery_status = %s,
                delivery_error = %s
            WHERE id = %s::uuid
            RETURNING id, user_id, requested_by, reason, token, status, created_at, decided_at, expires_at,
                      delivery_channel, access_scope, delivery_status, delivery_error
            """,
            (
                normalized_status,
                (delivery_error or "").strip() or None,
                request_id.strip(),
            ),
        ).fetchone()
    if row is None:
        return None
    return _row_to_dict(row)


def find_active_user_access(
    dsn: str,
    user_id: str,
    access_scopes: tuple[str, ...] | None = None,
) -> dict | None:
    normalized_scopes: tuple[str, ...] = tuple(
        _normalize_user_access_scope(item) for item in (access_scopes or tuple())
    )
    with _conn(dsn) as conn:
        if normalized_scopes:
            row = conn.execute(
                """
                SELECT id, user_id, requested_by, reason, token, status, created_at, decided_at, expires_at,
                       delivery_channel, access_scope, delivery_status, delivery_error
                FROM user_access_requests
                WHERE user_id = %s::uuid
                  AND status = 'approved'
                  AND expires_at > NOW()
                  AND access_scope = ANY(%s)
                ORDER BY decided_at DESC NULLS LAST, created_at DESC
                LIMIT 1
                """,
                (user_id.strip(), list(normalized_scopes)),
            ).fetchone()
        else:
            row = conn.execute(
                """
                SELECT id, user_id, requested_by, reason, token, status, created_at, decided_at, expires_at,
                       delivery_channel, access_scope, delivery_status, delivery_error
                FROM user_access_requests
                WHERE user_id = %s::uuid
                  AND status = 'approved'
                  AND expires_at > NOW()
                ORDER BY decided_at DESC NULLS LAST, created_at DESC
                LIMIT 1
                """,
                (user_id.strip(),),
            ).fetchone()
    if row is None:
        return None
    return _row_to_dict(row)


def has_active_user_access(
    dsn: str,
    user_id: str,
    access_scopes: tuple[str, ...] | None = None,
) -> bool:
    return find_active_user_access(dsn, user_id, access_scopes=access_scopes) is not None


def list_user_access_requests(dsn: str, user_id: str) -> list[dict]:
    with _conn(dsn) as conn:
        rows = conn.execute(
            """
            SELECT id, user_id, requested_by, reason, token, status, created_at, decided_at, expires_at,
                   delivery_channel, access_scope, delivery_status, delivery_error
            FROM user_access_requests
            WHERE user_id = %s::uuid
            ORDER BY created_at DESC
            LIMIT 20
            """,
            (user_id.strip(),),
        ).fetchall()
    return [_row_to_dict(row) for row in rows]


def list_marketing_templates(dsn: str) -> list[dict]:
    with _conn(dsn) as conn:
        rows = conn.execute(
            """
            SELECT id, slug, name, subject_template, body_template, builder_schema, created_by, created_at, updated_at
            FROM marketing_email_templates
            ORDER BY updated_at DESC, name
            """
        ).fetchall()
    return [_row_to_dict(row) for row in rows]


def get_marketing_template(dsn: str, template_id: str) -> Optional[dict]:
    with _conn(dsn) as conn:
        row = conn.execute(
            """
            SELECT id, slug, name, subject_template, body_template, builder_schema, created_by, created_at, updated_at
            FROM marketing_email_templates
            WHERE id = %s::uuid
            """,
            (template_id.strip(),),
        ).fetchone()
    if row is None:
        return None
    return _row_to_dict(row)


def create_marketing_template(
    dsn: str,
    slug: str,
    name: str,
    subject_template: str,
    body_template: str,
    builder_schema: dict[str, Any] | None,
    created_by: str,
) -> dict:
    with _conn(dsn) as conn:
        row = conn.execute(
            """
            INSERT INTO marketing_email_templates (
                id, slug, name, subject_template, body_template, builder_schema, created_by, created_at, updated_at
            )
            VALUES (%s::uuid, %s, %s, %s, %s, %s::jsonb, %s, NOW(), NOW())
            RETURNING id, slug, name, subject_template, body_template, builder_schema, created_by, created_at, updated_at
            """,
            (
                str(uuid4()),
                slug.strip().lower(),
                name.strip(),
                subject_template,
                body_template,
                _to_json(builder_schema) if builder_schema is not None else None,
                created_by.strip().lower(),
            ),
        ).fetchone()
    return _row_to_dict(row)


def update_marketing_template(
    dsn: str,
    template_id: str,
    slug: str,
    name: str,
    subject_template: str,
    body_template: str,
    builder_schema: dict[str, Any] | None,
) -> Optional[dict]:
    with _conn(dsn) as conn:
        row = conn.execute(
            """
            UPDATE marketing_email_templates
            SET slug = %s,
                name = %s,
                subject_template = %s,
                body_template = %s,
                builder_schema = %s::jsonb,
                updated_at = NOW()
            WHERE id = %s::uuid
            RETURNING id, slug, name, subject_template, body_template, builder_schema, created_by, created_at, updated_at
            """,
            (
                slug.strip().lower(),
                name.strip(),
                subject_template,
                body_template,
                _to_json(builder_schema) if builder_schema is not None else None,
                template_id.strip(),
            ),
        ).fetchone()
    return _row_to_dict(row) if row is not None else None


def delete_marketing_template(dsn: str, template_id: str) -> bool:
    with _conn(dsn) as conn:
        result = conn.execute(
            "DELETE FROM marketing_email_templates WHERE id = %s::uuid",
            (template_id.strip(),),
        )
        return result.rowcount > 0


def log_marketing_campaign(
    dsn: str,
    template_id: Optional[str],
    subject: str,
    body: str,
    recipients_count: int,
    sent_count: int,
    created_by: str,
    payload: dict,
) -> dict:
    with _conn(dsn) as conn:
        row = conn.execute(
            """
            INSERT INTO marketing_campaign_log (
                id, template_id, subject, body, recipients_count, sent_count, created_by, created_at, payload
            )
            VALUES (
                %s::uuid,
                %s::uuid,
                %s,
                %s,
                %s,
                %s,
                %s,
                NOW(),
                %s::jsonb
            )
            RETURNING id, template_id, subject, body, recipients_count, sent_count, created_by, created_at, payload
            """,
            (
                str(uuid4()),
                template_id.strip() if template_id else None,
                subject,
                body,
                int(recipients_count),
                int(sent_count),
                created_by.strip().lower(),
                _to_json(payload),
            ),
        ).fetchone()
    return _row_to_dict(row)


def list_marketing_campaigns(dsn: str, limit: int = 20) -> list[dict]:
    safe_limit = max(1, min(int(limit), 200))
    with _conn(dsn) as conn:
        rows = conn.execute(
            """
            SELECT id, template_id, subject, body, recipients_count, sent_count, created_by, created_at, payload
            FROM marketing_campaign_log
            ORDER BY created_at DESC
            LIMIT %s
            """,
            (safe_limit,),
        ).fetchall()
    return [_row_to_dict(row) for row in rows]


def _to_json(value: Any) -> str:
    import json

    return json.dumps(value, ensure_ascii=False)


def _normalize_user_access_channel(value: str) -> str:
    candidate = (value or "").strip().lower() or "email"
    if candidate not in USER_ACCESS_CHANNELS:
        raise ValueError("delivery_channel must be one of: email, notification")
    return candidate


def _normalize_user_access_scope(value: str) -> str:
    candidate = (value or "").strip().lower() or "insights"
    if candidate not in USER_ACCESS_SCOPES:
        raise ValueError("access_scope must be one of: insights, simulate, delete")
    return candidate


def _normalize_user_access_hours(value: int) -> int:
    try:
        hours = int(value)
    except (TypeError, ValueError) as exc:
        raise ValueError("expires_hours must be an integer") from exc
    if hours < 1:
        raise ValueError("expires_hours must be at least 1 hour")
    if hours > 720:
        raise ValueError("expires_hours must not exceed 720 hours")
    return hours


def _row_to_dict(row: dict) -> dict:
    result: dict = {}
    for key, value in row.items():
        if isinstance(value, datetime):
            result[key] = value.isoformat()
        else:
            result[key] = str(value) if hasattr(value, "hex") and key in {"id", "user_id", "token", "template_id"} else value
    return result


def _parse_iso(value: str | None) -> datetime | None:
    if not value:
        return None
    try:
        parsed = datetime.fromisoformat(str(value))
    except ValueError:
        return None
    if parsed.tzinfo is None:
        return parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc)
