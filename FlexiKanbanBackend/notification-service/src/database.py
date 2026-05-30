from __future__ import annotations

from contextlib import contextmanager
from dataclasses import dataclass
from datetime import datetime
from typing import Iterator, Optional
from uuid import UUID, uuid4

import psycopg
from psycopg.rows import dict_row
from psycopg.types.json import Json

from .models import ScopePreferenceOut, VALID_SCOPES


@dataclass(frozen=True)
class GlobalSettingsRecord:
    user_id: UUID
    email_enabled: bool
    consent_granted: bool
    timezone: str
    delivery_hour: int
    delivery_slot_id: UUID
    updated_at: datetime


@dataclass(frozen=True)
class DeliverySlotRecord:
    id: UUID
    hour: int
    minute: int
    label: str
    created_at: datetime
    updated_at: datetime


@dataclass(frozen=True)
class UserNoticeRecord:
    id: UUID
    user_id: UUID
    notice_type: str
    title: str
    message: str
    payload: dict
    created_at: datetime
    acknowledged_at: Optional[datetime]


class NotificationRepository:
    def __init__(
        self,
        postgres_dsn: str,
        default_timezone: str,
        default_delivery_hour: int,
        default_delivery_slots: list[tuple[int, int]],
    ) -> None:
        self._dsn = postgres_dsn
        self._default_timezone = default_timezone
        self._default_delivery_hour = default_delivery_hour
        self._default_delivery_slots = default_delivery_slots

    @contextmanager
    def _conn(self) -> Iterator[psycopg.Connection]:
        conn = psycopg.connect(self._dsn, row_factory=dict_row)
        try:
            yield conn
            conn.commit()
        except Exception:
            conn.rollback()
            raise
        finally:
            conn.close()

    def migrate(self) -> None:
        with self._conn() as conn:
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS notification_delivery_slots (
                    id UUID PRIMARY KEY,
                    hour SMALLINT NOT NULL,
                    minute SMALLINT NOT NULL,
                    label TEXT NOT NULL,
                    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
                    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
                    UNIQUE (hour, minute),
                    CHECK (hour >= 0 AND hour <= 23),
                    CHECK (minute >= 0 AND minute <= 59)
                );
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS notification_user_settings (
                    user_id UUID PRIMARY KEY,
                    email_enabled BOOLEAN NOT NULL DEFAULT true,
                    consent_granted BOOLEAN NOT NULL DEFAULT true,
                    timezone TEXT NOT NULL DEFAULT 'UTC',
                    delivery_hour SMALLINT NOT NULL DEFAULT 9,
                    delivery_slot_id UUID,
                    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
                    CHECK (delivery_hour >= 0 AND delivery_hour <= 23)
                );
                """
            )
            conn.execute(
                """
                ALTER TABLE notification_user_settings
                ADD COLUMN IF NOT EXISTS delivery_slot_id UUID;
                """
            )
            conn.execute(
                """
                ALTER TABLE notification_user_settings
                ALTER COLUMN email_enabled SET DEFAULT true,
                ALTER COLUMN consent_granted SET DEFAULT true;
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS notification_scope_preferences (
                    user_id UUID NOT NULL,
                    scope_type TEXT NOT NULL,
                    scope_id UUID NOT NULL,
                    email_enabled BOOLEAN NOT NULL,
                    delivery_hour SMALLINT,
                    delivery_slot_id UUID,
                    updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
                    PRIMARY KEY (user_id, scope_type, scope_id),
                    CHECK (scope_type IN ('project', 'board', 'column', 'task')),
                    CHECK (delivery_hour IS NULL OR (delivery_hour >= 0 AND delivery_hour <= 23))
                );
                """
            )
            conn.execute(
                """
                ALTER TABLE notification_scope_preferences
                ADD COLUMN IF NOT EXISTS delivery_slot_id UUID;
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS notification_delivery_log (
                    user_id UUID NOT NULL,
                    task_id UUID NOT NULL,
                    slot_ts TIMESTAMP NOT NULL,
                    sent_at TIMESTAMP NOT NULL DEFAULT NOW(),
                    PRIMARY KEY (user_id, task_id, slot_ts)
                );
                """
            )
            conn.execute(
                """
                CREATE TABLE IF NOT EXISTS notification_user_notices (
                    id UUID PRIMARY KEY,
                    user_id UUID NOT NULL,
                    notice_type TEXT NOT NULL,
                    title TEXT NOT NULL,
                    message TEXT NOT NULL,
                    payload JSONB NOT NULL DEFAULT '{}'::jsonb,
                    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
                    acknowledged_at TIMESTAMP NULL
                );
                """
            )

            self._seed_delivery_slots(conn)
            self._ensure_parent_settings_rows(conn)
            self._backfill_slot_links(conn)
            self._apply_foreign_keys(conn)
            self._apply_schema_comments(conn)

    def _apply_schema_comments(self, conn: psycopg.Connection) -> None:
        for statement in _notification_schema_comment_statements():
            conn.execute(statement)

    def list_delivery_slots(self) -> list[DeliverySlotRecord]:
        with self._conn() as conn:
            rows = conn.execute(
                """
                SELECT id, hour, minute, label, created_at, updated_at
                FROM notification_delivery_slots
                ORDER BY hour, minute, label
                """
            ).fetchall()
        return [self._slot_from_row(row) for row in rows]

    def get_delivery_slot_map(self) -> dict[UUID, DeliverySlotRecord]:
        slots = self.list_delivery_slots()
        return {slot.id: slot for slot in slots}

    def create_delivery_slot(self, hour: int, minute: int, label: str) -> DeliverySlotRecord:
        with self._conn() as conn:
            if conn.execute(
                """
                SELECT 1
                FROM notification_delivery_slots
                WHERE hour = %s AND minute = %s
                """,
                (hour, minute),
            ).fetchone():
                raise ValueError("slot with this time already exists")

            slot_id = uuid4()
            row = conn.execute(
                """
                INSERT INTO notification_delivery_slots (id, hour, minute, label, created_at, updated_at)
                VALUES (%s, %s, %s, %s, NOW(), NOW())
                RETURNING id, hour, minute, label, created_at, updated_at
                """,
                (slot_id, hour, minute, label),
            ).fetchone()
        return self._slot_from_row(row)

    def update_delivery_slot(self, slot_id: UUID, hour: int, minute: int, label: str) -> DeliverySlotRecord:
        with self._conn() as conn:
            existing = conn.execute(
                """
                SELECT id, hour, minute, label
                FROM notification_delivery_slots
                WHERE id = %s
                """,
                (slot_id,),
            ).fetchone()
            if existing is None:
                raise ValueError("slot not found")

            duplicate = conn.execute(
                """
                SELECT id
                FROM notification_delivery_slots
                WHERE hour = %s AND minute = %s AND id <> %s
                """,
                (hour, minute, slot_id),
            ).fetchone()
            if duplicate is not None:
                raise ValueError("slot with this time already exists")

            row = conn.execute(
                """
                UPDATE notification_delivery_slots
                SET hour = %s,
                    minute = %s,
                    label = %s,
                    updated_at = NOW()
                WHERE id = %s
                RETURNING id, hour, minute, label, created_at, updated_at
                """,
                (hour, minute, label, slot_id),
            ).fetchone()

            affected_user_rows = conn.execute(
                """
                SELECT user_id FROM notification_user_settings WHERE delivery_slot_id = %s
                UNION
                SELECT user_id FROM notification_scope_preferences WHERE delivery_slot_id = %s
                """,
                (slot_id, slot_id),
            ).fetchall()
            affected_user_ids = [user_row["user_id"] for user_row in affected_user_rows]

            conn.execute(
                """
                UPDATE notification_user_settings
                SET delivery_hour = %s,
                    updated_at = NOW()
                WHERE delivery_slot_id = %s
                """,
                (hour, slot_id),
            )
            conn.execute(
                """
                UPDATE notification_scope_preferences
                SET delivery_hour = %s,
                    updated_at = NOW()
                WHERE delivery_slot_id = %s
                """,
                (hour, slot_id),
            )

            if existing["hour"] != hour or existing["minute"] != minute or existing["label"] != label:
                for user_id in affected_user_ids:
                    self._insert_notice(
                        conn,
                        user_id=user_id,
                        notice_type="notification-grid-updated",
                        title="Время уведомлений обновлено",
                        message=(
                            f"Слот {existing['hour']:02d}:{existing['minute']:02d} "
                            f"обновлён на {hour:02d}:{minute:02d}."
                        ),
                        payload={
                            "reason": "slot_updated",
                            "slot_id": str(slot_id),
                            "old": {
                                "hour": existing["hour"],
                                "minute": existing["minute"],
                                "label": existing["label"],
                            },
                            "new": {
                                "hour": hour,
                                "minute": minute,
                                "label": label,
                            },
                        },
                    )

        return self._slot_from_row(row)

    def delete_delivery_slot(self, slot_id: UUID) -> dict:
        with self._conn() as conn:
            slot_row = conn.execute(
                """
                SELECT id, hour, minute, label, created_at, updated_at
                FROM notification_delivery_slots
                WHERE id = %s
                """,
                (slot_id,),
            ).fetchone()
            if slot_row is None:
                raise ValueError("slot not found")
            slot = self._slot_from_row(slot_row)

            remaining_rows = conn.execute(
                """
                SELECT id, hour, minute, label, created_at, updated_at
                FROM notification_delivery_slots
                WHERE id <> %s
                ORDER BY hour, minute, label
                """,
                (slot_id,),
            ).fetchall()
            if not remaining_rows:
                raise ValueError("at least one slot must remain")
            remaining = [self._slot_from_row(row) for row in remaining_rows]
            fallback = self._nearest_slot(remaining, slot.hour, slot.minute)

            affected_user_rows = conn.execute(
                """
                SELECT user_id FROM notification_user_settings WHERE delivery_slot_id = %s
                UNION
                SELECT user_id FROM notification_scope_preferences WHERE delivery_slot_id = %s
                """,
                (slot_id, slot_id),
            ).fetchall()
            affected_user_ids = [row["user_id"] for row in affected_user_rows]

            conn.execute(
                """
                UPDATE notification_user_settings
                SET delivery_slot_id = %s,
                    delivery_hour = %s,
                    updated_at = NOW()
                WHERE delivery_slot_id = %s
                """,
                (fallback.id, fallback.hour, slot_id),
            )
            conn.execute(
                """
                UPDATE notification_scope_preferences
                SET delivery_slot_id = %s,
                    delivery_hour = %s,
                    updated_at = NOW()
                WHERE delivery_slot_id = %s
                """,
                (fallback.id, fallback.hour, slot_id),
            )

            conn.execute(
                """
                DELETE FROM notification_delivery_slots
                WHERE id = %s
                """,
                (slot_id,),
            )

            for user_id in affected_user_ids:
                self._insert_notice(
                    conn,
                    user_id=user_id,
                    notice_type="notification-grid-updated",
                    title="Время уведомлений изменено",
                    message=(
                        f"Слот {slot.hour:02d}:{slot.minute:02d} удалён. "
                        f"Временная замена: {fallback.hour:02d}:{fallback.minute:02d}."
                    ),
                    payload={
                        "reason": "slot_deleted",
                        "old_slot": {
                            "id": str(slot.id),
                            "hour": slot.hour,
                            "minute": slot.minute,
                            "label": slot.label,
                        },
                        "new_slot": {
                            "id": str(fallback.id),
                            "hour": fallback.hour,
                            "minute": fallback.minute,
                            "label": fallback.label,
                        },
                    },
                )

            return {
                "deleted": True,
                "deleted_slot_id": slot.id,
                "fallback_slot_id": fallback.id,
                "affected_users": len(affected_user_ids),
            }

    def upsert_global_settings(
        self,
        user_id: UUID,
        email_enabled: bool,
        consent_granted: bool,
        timezone: str,
        delivery_hour: Optional[int],
        delivery_slot_id: Optional[UUID],
    ) -> GlobalSettingsRecord:
        with self._conn() as conn:
            selected_slot = self._resolve_slot(conn, delivery_slot_id, delivery_hour)
            row = conn.execute(
                """
                INSERT INTO notification_user_settings (
                    user_id, email_enabled, consent_granted, timezone, delivery_hour, delivery_slot_id, updated_at
                )
                VALUES (%s, %s, %s, %s, %s, %s, NOW())
                ON CONFLICT (user_id) DO UPDATE SET
                    email_enabled = EXCLUDED.email_enabled,
                    consent_granted = EXCLUDED.consent_granted,
                    timezone = EXCLUDED.timezone,
                    delivery_hour = EXCLUDED.delivery_hour,
                    delivery_slot_id = EXCLUDED.delivery_slot_id,
                    updated_at = NOW()
                RETURNING user_id, email_enabled, consent_granted, timezone, delivery_hour, delivery_slot_id, updated_at
                """,
                (user_id, email_enabled, consent_granted, timezone, selected_slot.hour, selected_slot.id),
            ).fetchone()
            return self._global_from_row(row)

    def get_global_settings(self, user_id: UUID) -> GlobalSettingsRecord:
        with self._conn() as conn:
            return self._ensure_global_settings_row(conn, user_id)

    def list_scope_preferences(self, user_id: UUID) -> list[ScopePreferenceOut]:
        with self._conn() as conn:
            rows = conn.execute(
                """
                SELECT scope_type, scope_id, email_enabled, delivery_hour, delivery_slot_id
                FROM notification_scope_preferences
                WHERE user_id = %s
                ORDER BY scope_type, scope_id
                """,
                (user_id,),
            ).fetchall()

        result: list[ScopePreferenceOut] = []
        for row in rows:
            result.append(
                ScopePreferenceOut(
                    scope_type=row["scope_type"],
                    scope_id=row["scope_id"],
                    email_enabled=row["email_enabled"],
                    delivery_hour=row["delivery_hour"],
                    delivery_slot_id=row["delivery_slot_id"],
                )
            )
        return result

    def get_scope_preference_map(self, user_id: UUID) -> dict[tuple[str, UUID], ScopePreferenceOut]:
        items = self.list_scope_preferences(user_id)
        result: dict[tuple[str, UUID], ScopePreferenceOut] = {}
        for item in items:
            result[(item.scope_type, item.scope_id)] = item
        return result

    def upsert_scope_preference(
        self,
        user_id: UUID,
        scope_type: str,
        scope_id: UUID,
        email_enabled: bool,
        delivery_hour: Optional[int],
        delivery_slot_id: Optional[UUID],
    ) -> ScopePreferenceOut:
        if scope_type not in VALID_SCOPES:
            raise ValueError(f"invalid scope_type={scope_type}")

        with self._conn() as conn:
            self._ensure_global_settings_row(conn, user_id)
            slot: Optional[DeliverySlotRecord] = None
            if delivery_hour is not None or delivery_slot_id is not None:
                slot = self._resolve_slot(conn, delivery_slot_id, delivery_hour)

            row = conn.execute(
                """
                INSERT INTO notification_scope_preferences (
                    user_id, scope_type, scope_id, email_enabled, delivery_hour, delivery_slot_id, updated_at
                )
                VALUES (%s, %s, %s, %s, %s, %s, NOW())
                ON CONFLICT (user_id, scope_type, scope_id) DO UPDATE SET
                    email_enabled = EXCLUDED.email_enabled,
                    delivery_hour = EXCLUDED.delivery_hour,
                    delivery_slot_id = EXCLUDED.delivery_slot_id,
                    updated_at = NOW()
                RETURNING scope_type, scope_id, email_enabled, delivery_hour, delivery_slot_id
                """,
                (
                    user_id,
                    scope_type,
                    scope_id,
                    email_enabled,
                    slot.hour if slot is not None else None,
                    slot.id if slot is not None else None,
                ),
            ).fetchone()

        return ScopePreferenceOut(
            scope_type=row["scope_type"],
            scope_id=row["scope_id"],
            email_enabled=row["email_enabled"],
            delivery_hour=row["delivery_hour"],
            delivery_slot_id=row["delivery_slot_id"],
        )

    def delete_scope_preference(self, user_id: UUID, scope_type: str, scope_id: UUID) -> bool:
        if scope_type not in VALID_SCOPES:
            raise ValueError(f"invalid scope_type={scope_type}")
        with self._conn() as conn:
            result = conn.execute(
                """
                DELETE FROM notification_scope_preferences
                WHERE user_id = %s AND scope_type = %s AND scope_id = %s
                """,
                (user_id, scope_type, scope_id),
            )
            return result.rowcount > 0

    def mark_slot_sent(self, user_id: UUID, task_id: UUID, slot_ts: datetime) -> bool:
        with self._conn() as conn:
            self._ensure_global_settings_row(conn, user_id)
            row = conn.execute(
                """
                INSERT INTO notification_delivery_log (user_id, task_id, slot_ts, sent_at)
                VALUES (%s, %s, %s, NOW())
                ON CONFLICT (user_id, task_id, slot_ts) DO NOTHING
                RETURNING user_id
                """,
                (user_id, task_id, slot_ts),
            ).fetchone()
            return row is not None

    def was_slot_sent(self, user_id: UUID, task_id: UUID, slot_ts: datetime) -> bool:
        with self._conn() as conn:
            row = conn.execute(
                """
                SELECT 1
                FROM notification_delivery_log
                WHERE user_id = %s AND task_id = %s AND slot_ts = %s
                """,
                (user_id, task_id, slot_ts),
            ).fetchone()
            return row is not None

    def list_user_notices(self, user_id: UUID, only_active: bool = True) -> list[UserNoticeRecord]:
        where = "WHERE user_id = %s"
        args: list = [user_id]
        if only_active:
            where += " AND acknowledged_at IS NULL"

        with self._conn() as conn:
            rows = conn.execute(
                f"""
                SELECT id, user_id, notice_type, title, message, payload, created_at, acknowledged_at
                FROM notification_user_notices
                {where}
                ORDER BY created_at DESC
                """,
                args,
            ).fetchall()

        result: list[UserNoticeRecord] = []
        for row in rows:
            result.append(
                UserNoticeRecord(
                    id=row["id"],
                    user_id=row["user_id"],
                    notice_type=row["notice_type"],
                    title=row["title"],
                    message=row["message"],
                    payload=row["payload"] or {},
                    created_at=row["created_at"],
                    acknowledged_at=row["acknowledged_at"],
                )
            )
        return result

    def acknowledge_notice(self, user_id: UUID, notice_id: UUID) -> bool:
        with self._conn() as conn:
            row = conn.execute(
                """
                UPDATE notification_user_notices
                SET acknowledged_at = NOW()
                WHERE id = %s
                  AND user_id = %s
                  AND acknowledged_at IS NULL
                RETURNING id
                """,
                (notice_id, user_id),
            ).fetchone()
            return row is not None

    def create_notice(
        self,
        user_id: UUID,
        notice_type: str,
        title: str,
        message: str,
        payload: Optional[dict] = None,
    ) -> UUID:
        with self._conn() as conn:
            return self._insert_notice(conn, user_id, notice_type, title, message, payload or {})

    def _insert_notice(
        self,
        conn: psycopg.Connection,
        user_id: UUID,
        notice_type: str,
        title: str,
        message: str,
        payload: dict,
    ) -> UUID:
        self._ensure_global_settings_row(conn, user_id)
        notice_id = uuid4()
        conn.execute(
            """
            INSERT INTO notification_user_notices (
                id, user_id, notice_type, title, message, payload, created_at
            )
            VALUES (%s, %s, %s, %s, %s, %s, NOW())
            """,
            (notice_id, user_id, notice_type, title, message, Json(payload)),
        )
        return notice_id

    def _seed_delivery_slots(self, conn: psycopg.Connection) -> None:
        desired = self._default_delivery_slots or [(self._default_delivery_hour, 0)]
        for hour, minute in desired:
            label = f"{hour:02d}:{minute:02d}"
            conn.execute(
                """
                INSERT INTO notification_delivery_slots (id, hour, minute, label, created_at, updated_at)
                SELECT %s, %s, %s, %s, NOW(), NOW()
                WHERE NOT EXISTS (
                    SELECT 1
                    FROM notification_delivery_slots
                    WHERE hour = %s AND minute = %s
                )
                """,
                (uuid4(), hour, minute, label, hour, minute),
            )

    def _ensure_parent_settings_rows(self, conn: psycopg.Connection) -> None:
        rows = conn.execute(
            """
            SELECT DISTINCT source.user_id
            FROM (
                SELECT user_id FROM notification_scope_preferences
                UNION
                SELECT user_id FROM notification_delivery_log
                UNION
                SELECT user_id FROM notification_user_notices
            ) AS source
            """
        ).fetchall()
        for row in rows:
            self._ensure_global_settings_row(conn, row["user_id"])

    def _backfill_slot_links(self, conn: psycopg.Connection) -> None:
        slots = self._list_slots_in_conn(conn)
        if not slots:
            return
        slots_by_id = {slot.id: slot for slot in slots}

        for row in conn.execute(
            """
            SELECT user_id, delivery_hour, delivery_slot_id
            FROM notification_user_settings
            """
        ).fetchall():
            slot = slots_by_id.get(row["delivery_slot_id"])
            if slot is not None and row["delivery_hour"] == slot.hour:
                continue
            selected = slot or self._nearest_slot(slots, row["delivery_hour"], 0)
            conn.execute(
                """
                UPDATE notification_user_settings
                SET delivery_slot_id = %s,
                    delivery_hour = %s,
                    updated_at = NOW()
                WHERE user_id = %s
                """,
                (selected.id, selected.hour, row["user_id"]),
            )

        for row in conn.execute(
            """
            SELECT user_id, scope_type, scope_id, delivery_hour, delivery_slot_id
            FROM notification_scope_preferences
            """
        ).fetchall():
            slot = slots_by_id.get(row["delivery_slot_id"])
            if slot is not None:
                if row["delivery_hour"] == slot.hour:
                    continue
                selected = slot
            elif row["delivery_hour"] is None:
                if row["delivery_slot_id"] is None:
                    continue
                conn.execute(
                    """
                    UPDATE notification_scope_preferences
                    SET delivery_slot_id = NULL,
                        updated_at = NOW()
                    WHERE user_id = %s AND scope_type = %s AND scope_id = %s
                    """,
                    (row["user_id"], row["scope_type"], row["scope_id"]),
                )
                continue
            else:
                selected = self._nearest_slot(slots, row["delivery_hour"], 0)
            conn.execute(
                """
                UPDATE notification_scope_preferences
                SET delivery_slot_id = %s,
                    delivery_hour = %s,
                    updated_at = NOW()
                WHERE user_id = %s AND scope_type = %s AND scope_id = %s
                """,
                (selected.id, selected.hour, row["user_id"], row["scope_type"], row["scope_id"]),
            )

    def _apply_foreign_keys(self, conn: psycopg.Connection) -> None:
        conn.execute(
            """
            ALTER TABLE notification_user_settings
            ALTER COLUMN delivery_slot_id SET NOT NULL
            """
        )
        self._add_constraint_if_missing(
            conn,
            table_name="notification_user_settings",
            constraint_name="notification_user_settings_delivery_slot_id_fkey",
            statement="""
                ALTER TABLE notification_user_settings
                ADD CONSTRAINT notification_user_settings_delivery_slot_id_fkey
                FOREIGN KEY (delivery_slot_id)
                REFERENCES notification_delivery_slots(id)
                ON DELETE RESTRICT
            """,
        )
        self._add_constraint_if_missing(
            conn,
            table_name="notification_scope_preferences",
            constraint_name="notification_scope_preferences_user_id_fkey",
            statement="""
                ALTER TABLE notification_scope_preferences
                ADD CONSTRAINT notification_scope_preferences_user_id_fkey
                FOREIGN KEY (user_id)
                REFERENCES notification_user_settings(user_id)
                ON DELETE CASCADE
            """,
        )
        self._add_constraint_if_missing(
            conn,
            table_name="notification_scope_preferences",
            constraint_name="notification_scope_preferences_delivery_slot_id_fkey",
            statement="""
                ALTER TABLE notification_scope_preferences
                ADD CONSTRAINT notification_scope_preferences_delivery_slot_id_fkey
                FOREIGN KEY (delivery_slot_id)
                REFERENCES notification_delivery_slots(id)
                ON DELETE RESTRICT
            """,
        )
        self._add_constraint_if_missing(
            conn,
            table_name="notification_delivery_log",
            constraint_name="notification_delivery_log_user_id_fkey",
            statement="""
                ALTER TABLE notification_delivery_log
                ADD CONSTRAINT notification_delivery_log_user_id_fkey
                FOREIGN KEY (user_id)
                REFERENCES notification_user_settings(user_id)
                ON DELETE CASCADE
            """,
        )
        self._add_constraint_if_missing(
            conn,
            table_name="notification_user_notices",
            constraint_name="notification_user_notices_user_id_fkey",
            statement="""
                ALTER TABLE notification_user_notices
                ADD CONSTRAINT notification_user_notices_user_id_fkey
                FOREIGN KEY (user_id)
                REFERENCES notification_user_settings(user_id)
                ON DELETE CASCADE
            """,
        )

    def _ensure_global_settings_row(
        self,
        conn: psycopg.Connection,
        user_id: UUID,
    ) -> GlobalSettingsRecord:
        row = conn.execute(
            """
            SELECT user_id, email_enabled, consent_granted, timezone, delivery_hour, delivery_slot_id, updated_at
            FROM notification_user_settings
            WHERE user_id = %s
            """,
            (user_id,),
        ).fetchone()
        if row is None:
            default_slot = self._resolve_slot(conn, None, self._default_delivery_hour)
            row = conn.execute(
                """
                INSERT INTO notification_user_settings (
                    user_id, email_enabled, consent_granted, timezone, delivery_hour, delivery_slot_id, updated_at
                )
                VALUES (%s, true, true, %s, %s, %s, NOW())
                ON CONFLICT (user_id) DO UPDATE SET user_id = EXCLUDED.user_id
                RETURNING user_id, email_enabled, consent_granted, timezone, delivery_hour, delivery_slot_id, updated_at
                """,
                (user_id, self._default_timezone, default_slot.hour, default_slot.id),
            ).fetchone()
            return self._global_from_row(row)

        if row["delivery_slot_id"] is None or not self._delivery_slot_exists(conn, row["delivery_slot_id"]):
            selected_slot = self._resolve_slot(conn, None, row["delivery_hour"])
            row = conn.execute(
                """
                UPDATE notification_user_settings
                SET delivery_slot_id = %s,
                    delivery_hour = %s,
                    updated_at = NOW()
                WHERE user_id = %s
                RETURNING user_id, email_enabled, consent_granted, timezone, delivery_hour, delivery_slot_id, updated_at
                """,
                (selected_slot.id, selected_slot.hour, user_id),
            ).fetchone()

        return self._global_from_row(row)

    def _resolve_slot(
        self,
        conn: psycopg.Connection,
        delivery_slot_id: Optional[UUID],
        delivery_hour: Optional[int],
    ) -> DeliverySlotRecord:
        slots = self._list_slots_in_conn(conn)
        if not slots:
            raise ValueError("delivery slots are not configured")

        if delivery_slot_id is not None:
            for slot in slots:
                if slot.id == delivery_slot_id:
                    return slot
            raise ValueError("delivery_slot_id not found")

        if delivery_hour is not None:
            return self._nearest_slot(slots, delivery_hour, 0)

        return self._nearest_slot(slots, self._default_delivery_hour, 0)

    def _list_slots_in_conn(self, conn: psycopg.Connection) -> list[DeliverySlotRecord]:
        rows = conn.execute(
            """
            SELECT id, hour, minute, label, created_at, updated_at
            FROM notification_delivery_slots
            ORDER BY hour, minute, label
            """
        ).fetchall()
        return [self._slot_from_row(row) for row in rows]

    @staticmethod
    def _delivery_slot_exists(conn: psycopg.Connection, slot_id: Optional[UUID]) -> bool:
        if slot_id is None:
            return False
        row = conn.execute(
            """
            SELECT 1
            FROM notification_delivery_slots
            WHERE id = %s
            """,
            (slot_id,),
        ).fetchone()
        return row is not None

    @staticmethod
    def _add_constraint_if_missing(
        conn: psycopg.Connection,
        table_name: str,
        constraint_name: str,
        statement: str,
    ) -> None:
        row = conn.execute(
            """
            SELECT 1
            FROM pg_constraint
            WHERE conname = %s
              AND conrelid = %s::regclass
            """,
            (constraint_name, table_name),
        ).fetchone()
        if row is None:
            conn.execute(statement)

    @staticmethod
    def _nearest_slot(slots: list[DeliverySlotRecord], hour: int, minute: int) -> DeliverySlotRecord:
        target = hour * 60 + minute

        def score(slot: DeliverySlotRecord) -> tuple[int, int, int]:
            current = slot.hour * 60 + slot.minute
            distance = abs(current - target)
            wrap_distance = 1440 - distance
            min_distance = min(distance, wrap_distance)
            return min_distance, current, 0

        return min(slots, key=score)

    @staticmethod
    def _slot_from_row(row: dict) -> DeliverySlotRecord:
        return DeliverySlotRecord(
            id=row["id"],
            hour=row["hour"],
            minute=row["minute"],
            label=row["label"],
            created_at=row["created_at"],
            updated_at=row["updated_at"],
        )

    @staticmethod
    def _global_from_row(row: dict) -> GlobalSettingsRecord:
        return GlobalSettingsRecord(
            user_id=row["user_id"],
            email_enabled=row["email_enabled"],
            consent_granted=row["consent_granted"],
            timezone=row["timezone"],
            delivery_hour=row["delivery_hour"],
            delivery_slot_id=row["delivery_slot_id"],
            updated_at=row["updated_at"],
        )


def _notification_schema_comment_statements() -> tuple[str, ...]:
    return (
        """
        COMMENT ON TABLE notification_delivery_slots IS
        'Reference grid of allowed delivery slots used by the notification scheduler and user preferences.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_slots.id IS
        'Stable identifier of the delivery slot referenced from user and scope notification settings.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_slots.hour IS
        'UTC hour of the slot start used for scheduling notification batches.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_slots.minute IS
        'UTC minute of the slot start used for scheduling notification batches.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_slots.label IS
        'Human-readable slot title shown in admin tools and settings forms.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_slots.created_at IS
        'Timestamp when the delivery slot row was created.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_slots.updated_at IS
        'Timestamp of the last delivery slot update.';
        """,
        """
        COMMENT ON TABLE notification_user_settings IS
        'Global per-user notification settings applied when no scope-level override exists.';
        """,
        """
        COMMENT ON COLUMN notification_user_settings.user_id IS
        'Identifier of the user who owns the global notification settings row.';
        """,
        """
        COMMENT ON COLUMN notification_user_settings.email_enabled IS
        'Whether email notifications are globally enabled for the user.';
        """,
        """
        COMMENT ON COLUMN notification_user_settings.consent_granted IS
        'Whether the user has granted consent required for email delivery.';
        """,
        """
        COMMENT ON COLUMN notification_user_settings.timezone IS
        'IANA timezone used to interpret user-facing delivery preferences.';
        """,
        """
        COMMENT ON COLUMN notification_user_settings.delivery_hour IS
        'Cached effective hour derived from the selected delivery slot for simpler filtering and backward compatibility.';
        """,
        """
        COMMENT ON COLUMN notification_user_settings.delivery_slot_id IS
        'Selected delivery slot from notification_delivery_slots used for the user''s default notification window.';
        """,
        """
        COMMENT ON COLUMN notification_user_settings.updated_at IS
        'Timestamp of the most recent global settings change.';
        """,
        """
        COMMENT ON TABLE notification_scope_preferences IS
        'Scope-specific notification overrides for project, board, column, or task entities.';
        """,
        """
        COMMENT ON COLUMN notification_scope_preferences.user_id IS
        'Owner of the scope-level notification preference.';
        """,
        """
        COMMENT ON COLUMN notification_scope_preferences.scope_type IS
        'Entity type for the override: project, board, column, or task.';
        """,
        """
        COMMENT ON COLUMN notification_scope_preferences.scope_id IS
        'Identifier of the scoped entity whose notifications override the global settings.';
        """,
        """
        COMMENT ON COLUMN notification_scope_preferences.email_enabled IS
        'Whether email notifications are enabled for this specific scope.';
        """,
        """
        COMMENT ON COLUMN notification_scope_preferences.delivery_hour IS
        'Cached effective hour derived from the selected slot for this scope override.';
        """,
        """
        COMMENT ON COLUMN notification_scope_preferences.delivery_slot_id IS
        'Selected delivery slot for this scope-specific override.';
        """,
        """
        COMMENT ON COLUMN notification_scope_preferences.updated_at IS
        'Timestamp of the most recent scope preference update.';
        """,
        """
        COMMENT ON TABLE notification_delivery_log IS
        'Deduplication log of notification deliveries to prevent repeated sends for the same task and slot.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_log.user_id IS
        'Recipient user who already received the notification.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_log.task_id IS
        'Task for which the notification was delivered.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_log.slot_ts IS
        'Normalized delivery slot timestamp used as the deduplication key.';
        """,
        """
        COMMENT ON COLUMN notification_delivery_log.sent_at IS
        'Actual timestamp when the notification delivery attempt was recorded as sent.';
        """,
        """
        COMMENT ON TABLE notification_user_notices IS
        'In-app notices generated by the notification service for a specific user.';
        """,
        """
        COMMENT ON COLUMN notification_user_notices.id IS
        'Identifier of the notice shown to the user.';
        """,
        """
        COMMENT ON COLUMN notification_user_notices.user_id IS
        'Recipient user of the in-app notice.';
        """,
        """
        COMMENT ON COLUMN notification_user_notices.notice_type IS
        'Machine-readable notice category used by clients to group or style the notice.';
        """,
        """
        COMMENT ON COLUMN notification_user_notices.title IS
        'Short notice title displayed in the UI.';
        """,
        """
        COMMENT ON COLUMN notification_user_notices.message IS
        'Full notice body shown to the user.';
        """,
        """
        COMMENT ON COLUMN notification_user_notices.payload IS
        'Structured metadata used by clients to deep-link or render contextual actions.';
        """,
        """
        COMMENT ON COLUMN notification_user_notices.created_at IS
        'Timestamp when the notice was created.';
        """,
        """
        COMMENT ON COLUMN notification_user_notices.acknowledged_at IS
        'Timestamp when the user acknowledged or dismissed the notice; NULL means still unread/unacknowledged.';
        """,
    )
