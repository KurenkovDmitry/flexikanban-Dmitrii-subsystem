from __future__ import annotations

import asyncio
import logging
import re
from datetime import datetime, timedelta, timezone
from typing import Iterable
from uuid import UUID
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from .database import GlobalSettingsRecord, NotificationRepository
from .email_publisher import EmailKafkaPublisher
from .models import NotificationCandidate, ScopePreferenceOut
from .project_client import ProjectServiceClient
from .template_renderer import EmailTemplateRenderer

logger = logging.getLogger("notification_service.scheduler")

_DURATION_PART_RE = re.compile(r"(?P<value>\d+)(?P<unit>[dhm])")


class NotificationScheduler:
    def __init__(
        self,
        repository: NotificationRepository,
        project_client: ProjectServiceClient,
        publisher: EmailKafkaPublisher,
        renderer: EmailTemplateRenderer,
        interval_minutes: int,
        window_hours: int,
        past_hours: int,
        frontend_base_url: str,
    ) -> None:
        self._repository = repository
        self._project_client = project_client
        self._publisher = publisher
        self._renderer = renderer
        self._interval_minutes = interval_minutes
        self._window_hours = window_hours
        self._past_hours = past_hours
        self._frontend_base_url = frontend_base_url.rstrip("/")
        self._task: asyncio.Task | None = None
        self._shutdown = asyncio.Event()

    def start(self) -> None:
        if self._task is not None:
            return
        self._task = asyncio.create_task(self._loop(), name="notification-scheduler")

    async def stop(self) -> None:
        self._shutdown.set()
        if self._task is not None:
            await self._task
            self._task = None
        self._publisher.close()

    async def run_once(self) -> None:
        slot_map = self._repository.get_delivery_slot_map()
        if not slot_map:
            logger.warning("notification scan: no delivery slots configured")
            return

        now_utc = datetime.now(timezone.utc)
        users_total = 0
        sent_emails = 0
        sent_items = 0
        received_candidates = False
        current_user_id: UUID | None = None
        current_user_candidates: list[NotificationCandidate] = []

        async for batch in self._project_client.stream_candidates_batches(
            window_hours=self._window_hours,
            past_hours=self._past_hours,
        ):
            if not batch:
                continue
            received_candidates = True
            for item in batch:
                if current_user_id is None:
                    current_user_id = item.user_id
                if item.user_id != current_user_id:
                    users_total += 1
                    delivered_emails, delivered_items = self._process_user_candidates(
                        current_user_candidates,
                        slot_map,
                        now_utc,
                    )
                    sent_emails += delivered_emails
                    sent_items += delivered_items
                    current_user_id = item.user_id
                    current_user_candidates = []
                current_user_candidates.append(item)

        if current_user_candidates:
            received_candidates = True
            users_total += 1
            delivered_emails, delivered_items = self._process_user_candidates(
                current_user_candidates,
                slot_map,
                now_utc,
            )
            sent_emails += delivered_emails
            sent_items += delivered_items

        if not received_candidates:
            logger.info("notification scan: no candidates")
            return

        logger.info(
            "notification scan completed: users=%s sent_emails=%s sent_items=%s",
            users_total,
            sent_emails,
            sent_items,
        )

    async def _loop(self) -> None:
        while not self._shutdown.is_set():
            wait_seconds = _seconds_until_next_tick(self._interval_minutes)
            logger.info("next notification scan in %.0fs", wait_seconds)
            try:
                await asyncio.wait_for(self._shutdown.wait(), timeout=wait_seconds)
                break
            except asyncio.TimeoutError:
                pass

            try:
                await self.run_once()
            except Exception:
                logger.exception("notification scan failed")

    def _process_user_candidates(
        self,
        user_candidates: list[NotificationCandidate],
        slot_map: dict[UUID, object],
        now_utc: datetime,
    ) -> tuple[int, int]:
        if not user_candidates:
            return 0, 0

        user_id = user_candidates[0].user_id
        global_settings = self._repository.get_global_settings(user_id)
        scope_map = self._repository.get_scope_preference_map(user_id)
        tz = _safe_timezone(global_settings.timezone)
        now_local = now_utc.astimezone(tz)

        selected: list[tuple[NotificationCandidate, datetime, bool]] = []
        for candidate in user_candidates:
            enabled, slot_id = _resolve_preference(global_settings, scope_map, candidate)
            if not enabled:
                continue

            slot = slot_map.get(slot_id)
            if slot is None:
                continue

            if not _slot_due_now(now_local, slot.hour, slot.minute, self._interval_minutes):
                continue

            due_at = _as_utc(candidate.due_at)
            notify_before = _resolve_notify_before(candidate)
            if notify_before is None:
                continue
            if due_at > now_utc + notify_before:
                continue

            slot_ts = _slot_bucket_utc(now_local, slot.hour, slot.minute)
            if self._repository.was_slot_sent(user_id, candidate.task_id, slot_ts):
                continue

            email_enabled = _email_channel_enabled(
                global_settings,
                has_enabled_scope_preference=_has_enabled_scope_preference(scope_map, candidate),
            )
            selected.append((candidate, slot_ts, email_enabled))

        if not selected:
            return 0, 0

        selected.sort(key=lambda c: c[0].due_at)
        delivered: list[tuple[NotificationCandidate, datetime, bool]] = []
        delivered_count = 0
        for item, slot_ts, email_enabled in selected:
            if self._repository.mark_slot_sent(user_id, item.task_id, slot_ts):
                delivered.append((item, slot_ts, email_enabled))
                self._create_task_notice(user_id, item, slot_ts, tz)
                delivered_count += 1

        if not delivered:
            return 0, 0

        email_items = [
            (item, slot_ts)
            for item, slot_ts, email_enabled in delivered
            if email_enabled and item.email.strip() != ""
        ]
        sent_email_count = 0
        if email_items:
            recipient_email = email_items[0][0].email
            subject, body = self._renderer.render(
                {
                    "generated_at": now_local.strftime("%Y-%m-%d %H:%M"),
                    "tasks_count": len(email_items),
                    "tasks": [
                        {
                            "task_id": str(item.task_id),
                            "task_title": item.task_title,
                            "project_title": item.project_title,
                            "board_title": item.board_title,
                            "column_title": item.column_title or "",
                            "due_at_local": _as_utc(item.due_at).astimezone(tz).strftime("%Y-%m-%d %H:%M"),
                            "task_url": _task_url(self._frontend_base_url, item),
                        }
                        for item, _ in email_items
                    ],
                }
            )
            try:
                self._publisher.publish(
                    to=recipient_email,
                    subject=subject,
                    body=body,
                    key=str(user_id),
                )
                sent_email_count = 1
            except Exception:
                logger.exception("email notification publish failed user_id=%s", user_id)

        return sent_email_count, delivered_count

    def _create_task_notice(
        self,
        user_id: UUID,
        item: NotificationCandidate,
        slot_ts: datetime,
        tz: ZoneInfo,
    ) -> None:
        due_at_local = _as_utc(item.due_at).astimezone(tz)
        task_url = _task_url(self._frontend_base_url, item)
        try:
            self._repository.create_notice(
                user_id=user_id,
                notice_type="task-reminder",
                title="Напоминание по задаче",
                message=f"{item.task_title}: дедлайн {due_at_local.strftime('%Y-%m-%d %H:%M')}",
                payload={
                    "task_id": str(item.task_id),
                    "task_title": item.task_title,
                    "project_id": str(item.project_id),
                    "project_title": item.project_title,
                    "board_id": str(item.board_id),
                    "board_title": item.board_title,
                    "column_id": str(item.column_id) if item.column_id is not None else None,
                    "column_title": item.column_title,
                    "due_at": _as_utc(item.due_at).isoformat(),
                    "due_at_local": due_at_local.isoformat(),
                    "slot_ts": slot_ts.isoformat(),
                    "task_url": task_url,
                },
            )
        except Exception:
            logger.exception("user notice creation failed user_id=%s task_id=%s", user_id, item.task_id)


def _seconds_until_next_tick(interval_minutes: int) -> float:
    now = datetime.now(timezone.utc)
    base = now.replace(second=0, microsecond=0)
    minute_remainder = base.minute % interval_minutes
    minutes_to_add = interval_minutes - minute_remainder
    if minute_remainder == 0 and now.second == 0 and now.microsecond == 0:
        minutes_to_add = interval_minutes
    next_tick = base + timedelta(minutes=minutes_to_add)
    return max((next_tick - now).total_seconds(), 1.0)


def _safe_timezone(name: str) -> ZoneInfo:
    try:
        return ZoneInfo(name)
    except ZoneInfoNotFoundError:
        return ZoneInfo("UTC")


def _as_utc(value: datetime) -> datetime:
    if value.tzinfo is None:
        return value.replace(tzinfo=timezone.utc)
    return value.astimezone(timezone.utc)


def _resolve_preference(
    global_settings: GlobalSettingsRecord,
    scope_map: dict[tuple[str, object], ScopePreferenceOut],
    candidate: NotificationCandidate,
) -> tuple[bool, UUID]:
    enabled = True
    slot_id = global_settings.delivery_slot_id

    chain: Iterable[tuple[str, object]] = (
        ("project", candidate.project_id),
        ("board", candidate.board_id),
        ("column", candidate.column_id),
        ("task", candidate.task_id),
    )
    for scope_type, scope_id in chain:
        if scope_id is None:
            continue
        pref = scope_map.get((scope_type, scope_id))
        if pref is None:
            continue
        enabled = pref.email_enabled
        if pref.delivery_slot_id is not None:
            slot_id = pref.delivery_slot_id

    return enabled, slot_id


def _has_enabled_scope_preference(
    scope_map: dict[tuple[str, object], ScopePreferenceOut],
    candidate: NotificationCandidate,
) -> bool:
    enabled = False
    chain: Iterable[tuple[str, object]] = (
        ("project", candidate.project_id),
        ("board", candidate.board_id),
        ("column", candidate.column_id),
        ("task", candidate.task_id),
    )
    for scope_type, scope_id in chain:
        if scope_id is None:
            continue
        pref = scope_map.get((scope_type, scope_id))
        if pref is not None:
            enabled = pref.email_enabled
    return enabled


def _email_channel_enabled(
    global_settings: GlobalSettingsRecord,
    has_enabled_scope_preference: bool,
) -> bool:
    if global_settings.email_enabled and global_settings.consent_granted:
        return True
    if has_enabled_scope_preference:
        return True

    # Older rows were auto-created as false/false even when the user never opted out.
    return not global_settings.email_enabled and not global_settings.consent_granted


def _resolve_notify_before(candidate: NotificationCandidate) -> timedelta | None:
    for raw in (
        candidate.task_notify_before,
        candidate.column_notify_before,
        candidate.board_notify_before,
        candidate.project_notify_before,
    ):
        if _is_disabled_duration(raw):
            return None
        parsed = _parse_duration(raw)
        if parsed is not None:
            return parsed
    return timedelta(hours=1)


def _parse_duration(raw: str | None) -> timedelta | None:
    if raw is None:
        return None
    value = raw.strip().lower()
    if value == "":
        return None
    if value in {"hourly", "hour"}:
        return timedelta(hours=1)
    if value in {"daily", "day"}:
        return timedelta(days=1)
    if value in {"weekly", "week"}:
        return timedelta(days=1)
    if value in {"monthly", "month"}:
        return timedelta(days=1)

    if value.isdigit():
        return timedelta(minutes=max(int(value), 0))

    try:
        if value.endswith("ms"):
            return timedelta(milliseconds=max(int(value[:-2]), 0))
        if value.endswith("s") and value[:-1].isdigit():
            return timedelta(seconds=max(int(value[:-1]), 0))
    except ValueError:
        return None

    total = timedelta(0)
    parts = list(_DURATION_PART_RE.finditer(value))
    if not parts:
        return None
    consumed = "".join(part.group(0) for part in parts)
    if consumed != value:
        return None
    for part in parts:
        num = int(part.group("value"))
        unit = part.group("unit")
        if unit == "d":
            total += timedelta(days=num)
        elif unit == "h":
            total += timedelta(hours=num)
        elif unit == "m":
            total += timedelta(minutes=num)
    return total


def _is_disabled_duration(raw: str | None) -> bool:
    if raw is None:
        return False
    return raw.strip().lower() in {"never", "none", "off", "disabled", "disable"}


def _slot_due_now(now_local: datetime, slot_hour: int, slot_minute: int, interval_minutes: int) -> bool:
    current = now_local.hour * 60 + now_local.minute
    previous = (current - max(interval_minutes, 1)) % 1440
    slot_total = slot_hour * 60 + slot_minute

    if interval_minutes >= 1440:
        return True
    if previous < current:
        return previous < slot_total <= current
    if previous > current:
        return slot_total > previous or slot_total <= current
    return slot_total == current


def _slot_bucket_utc(now_local: datetime, slot_hour: int, slot_minute: int) -> datetime:
    slot_local = now_local.replace(hour=slot_hour, minute=slot_minute, second=0, microsecond=0)
    if slot_local > now_local:
        slot_local = slot_local - timedelta(days=1)
    return slot_local.astimezone(timezone.utc).replace(tzinfo=None)


def _task_url(frontend_base_url: str, item: NotificationCandidate) -> str:
    return (
        f"{frontend_base_url}/projects/{item.project_id}"
        f"?board={item.board_id}&task={item.task_id}"
    )
