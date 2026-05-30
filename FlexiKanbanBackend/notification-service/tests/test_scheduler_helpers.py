from __future__ import annotations

import importlib
import sys
import types
import unittest
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from unittest.mock import patch
from uuid import UUID, uuid4

from src.models import NotificationCandidate, ScopePreferenceOut


def _load_scheduler_module():
    for module_name in ("src.scheduler", "src.database", "src.email_publisher", "src.project_client"):
        sys.modules.pop(module_name, None)

    fake_database = types.ModuleType("src.database")

    @dataclass(frozen=True)
    class GlobalSettingsRecord:
        user_id: UUID
        email_enabled: bool
        consent_granted: bool
        timezone: str
        delivery_hour: int
        delivery_slot_id: UUID
        updated_at: datetime

    class NotificationRepository:
        pass

    fake_database.GlobalSettingsRecord = GlobalSettingsRecord
    fake_database.NotificationRepository = NotificationRepository
    sys.modules["src.database"] = fake_database

    fake_publisher = types.ModuleType("src.email_publisher")

    class EmailKafkaPublisher:
        pass

    fake_publisher.EmailKafkaPublisher = EmailKafkaPublisher
    sys.modules["src.email_publisher"] = fake_publisher

    fake_project_client = types.ModuleType("src.project_client")

    class ProjectServiceClient:
        pass

    fake_project_client.ProjectServiceClient = ProjectServiceClient
    sys.modules["src.project_client"] = fake_project_client

    return importlib.import_module("src.scheduler"), GlobalSettingsRecord


class SchedulerHelpersTestCase(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.scheduler, cls.GlobalSettingsRecord = _load_scheduler_module()

    def _candidate(self, **overrides):
        payload = {
            "user_id": uuid4(),
            "email": "user@example.com",
            "project_id": uuid4(),
            "project_title": "Project",
            "board_id": uuid4(),
            "board_title": "Board",
            "task_id": uuid4(),
            "task_title": "Task",
            "due_at": datetime(2025, 1, 1, 12, 0, tzinfo=timezone.utc),
        }
        payload.update(overrides)
        return NotificationCandidate(**payload)

    def test_parse_duration_supports_minutes_seconds_and_compound(self) -> None:
        self.assertEqual(self.scheduler._parse_duration("90"), timedelta(minutes=90))
        self.assertEqual(self.scheduler._parse_duration("45s"), timedelta(seconds=45))
        self.assertEqual(self.scheduler._parse_duration("1500ms"), timedelta(milliseconds=1500))
        self.assertEqual(self.scheduler._parse_duration("1d2h30m"), timedelta(days=1, hours=2, minutes=30))
        self.assertEqual(self.scheduler._parse_duration("daily"), timedelta(days=1))
        self.assertEqual(self.scheduler._parse_duration("weekly"), timedelta(days=1))

    def test_parse_duration_rejects_invalid_formats(self) -> None:
        self.assertIsNone(self.scheduler._parse_duration(""))
        self.assertIsNone(self.scheduler._parse_duration("1h20"))
        self.assertIsNone(self.scheduler._parse_duration("10x"))
        self.assertIsNone(self.scheduler._parse_duration(None))

    def test_resolve_notify_before_uses_scope_precedence(self) -> None:
        candidate = self._candidate(
            project_notify_before="3h",
            board_notify_before="2h",
            column_notify_before="1h",
            task_notify_before="30m",
        )
        self.assertEqual(self.scheduler._resolve_notify_before(candidate), timedelta(minutes=30))

        candidate_without_task = self._candidate(
            project_notify_before="3h",
            board_notify_before="2h",
            column_notify_before=None,
            task_notify_before=None,
        )
        self.assertEqual(self.scheduler._resolve_notify_before(candidate_without_task), timedelta(hours=2))

        candidate_without_scopes = self._candidate(
            project_notify_before=None,
            board_notify_before=None,
            column_notify_before=None,
            task_notify_before=None,
        )
        self.assertEqual(self.scheduler._resolve_notify_before(candidate_without_scopes), timedelta(hours=1))

        disabled_candidate = self._candidate(project_notify_before="never")
        self.assertIsNone(self.scheduler._resolve_notify_before(disabled_candidate))

    def test_resolve_preference_uses_deepest_scope_and_slot_override(self) -> None:
        candidate = self._candidate(column_id=uuid4(), column_title="Todo")
        global_slot_id = uuid4()
        board_slot_id = uuid4()
        task_slot_id = uuid4()

        global_settings = self.GlobalSettingsRecord(
            user_id=candidate.user_id,
            email_enabled=True,
            consent_granted=True,
            timezone="UTC",
            delivery_hour=9,
            delivery_slot_id=global_slot_id,
            updated_at=datetime.now(timezone.utc),
        )
        scope_map = {
            ("project", candidate.project_id): ScopePreferenceOut(
                scope_type="project",
                scope_id=candidate.project_id,
                email_enabled=False,
                delivery_hour=10,
                delivery_slot_id=None,
            ),
            ("board", candidate.board_id): ScopePreferenceOut(
                scope_type="board",
                scope_id=candidate.board_id,
                email_enabled=True,
                delivery_hour=11,
                delivery_slot_id=board_slot_id,
            ),
            ("task", candidate.task_id): ScopePreferenceOut(
                scope_type="task",
                scope_id=candidate.task_id,
                email_enabled=True,
                delivery_hour=12,
                delivery_slot_id=task_slot_id,
            ),
        }

        enabled, slot_id = self.scheduler._resolve_preference(global_settings, scope_map, candidate)
        self.assertTrue(enabled)
        self.assertEqual(slot_id, task_slot_id)

    def test_slot_due_now_regular_window(self) -> None:
        now_local = datetime(2025, 1, 1, 10, 5, tzinfo=timezone.utc)
        self.assertTrue(self.scheduler._slot_due_now(now_local, slot_hour=10, slot_minute=0, interval_minutes=10))
        self.assertFalse(self.scheduler._slot_due_now(now_local, slot_hour=9, slot_minute=50, interval_minutes=10))

    def test_slot_due_now_across_midnight(self) -> None:
        now_local = datetime(2025, 1, 2, 0, 3, tzinfo=timezone.utc)
        self.assertTrue(self.scheduler._slot_due_now(now_local, slot_hour=23, slot_minute=58, interval_minutes=10))
        self.assertTrue(self.scheduler._slot_due_now(now_local, slot_hour=0, slot_minute=1, interval_minutes=10))
        self.assertFalse(self.scheduler._slot_due_now(now_local, slot_hour=12, slot_minute=0, interval_minutes=10))

    def test_slot_bucket_utc_uses_previous_day_for_future_slot(self) -> None:
        now_local = datetime(2025, 1, 1, 10, 15, tzinfo=timezone.utc)
        same_day_bucket = self.scheduler._slot_bucket_utc(now_local, slot_hour=10, slot_minute=0)
        previous_day_bucket = self.scheduler._slot_bucket_utc(now_local, slot_hour=11, slot_minute=0)

        self.assertEqual(same_day_bucket, datetime(2025, 1, 1, 10, 0))
        self.assertEqual(previous_day_bucket, datetime(2024, 12, 31, 11, 0))

    def test_safe_timezone_falls_back_to_utc(self) -> None:
        valid = self.scheduler._safe_timezone("Europe/Moscow")
        invalid = self.scheduler._safe_timezone("Invalid/Timezone")
        self.assertEqual(str(valid), "Europe/Moscow")
        self.assertEqual(str(invalid), "UTC")

    def test_as_utc_handles_naive_and_aware(self) -> None:
        naive = datetime(2025, 1, 1, 10, 0)
        aware = datetime(2025, 1, 1, 10, 0, tzinfo=timezone(timedelta(hours=3)))

        self.assertEqual(self.scheduler._as_utc(naive), datetime(2025, 1, 1, 10, 0, tzinfo=timezone.utc))
        self.assertEqual(self.scheduler._as_utc(aware), datetime(2025, 1, 1, 7, 0, tzinfo=timezone.utc))

    def test_task_url_is_constructed_from_ids(self) -> None:
        candidate = self._candidate()
        url = self.scheduler._task_url("https://frontend.example", candidate)
        self.assertIn(f"/projects/{candidate.project_id}", url)
        self.assertIn(f"board={candidate.board_id}", url)
        self.assertIn(f"task={candidate.task_id}", url)

    def test_seconds_until_next_tick_uses_current_time(self) -> None:
        class FixedDatetime(datetime):
            @classmethod
            def now(cls, tz=None):  # noqa: ANN001
                return cls(2025, 1, 1, 10, 15, 30, tzinfo=timezone.utc)

        with patch.object(self.scheduler, "datetime", FixedDatetime):
            seconds = self.scheduler._seconds_until_next_tick(interval_minutes=5)
        self.assertAlmostEqual(seconds, 270.0, places=6)


if __name__ == "__main__":
    unittest.main()
