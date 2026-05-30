from __future__ import annotations

import unittest
from dataclasses import dataclass
from datetime import datetime, timezone
from types import SimpleNamespace
from uuid import UUID, uuid4

from src.models import NotificationCandidate
from test_scheduler_helpers import _load_scheduler_module


@dataclass(frozen=True)
class _Slot:
    id: UUID
    hour: int
    minute: int


class _Repository:
    def __init__(self, user_id: UUID, slot: _Slot) -> None:
        self._slot = slot
        self._global_settings = {
            user_id: SimpleNamespace(
                user_id=user_id,
                email_enabled=True,
                consent_granted=True,
                timezone="UTC",
                delivery_hour=slot.hour,
                delivery_slot_id=slot.id,
                updated_at=datetime.now(timezone.utc),
            )
        }
        self.sent: list[tuple[UUID, UUID, datetime]] = []
        self.notices: list[dict] = []

    def get_delivery_slot_map(self):
        return {self._slot.id: self._slot}

    def get_global_settings(self, user_id: UUID):
        return self._global_settings[user_id]

    def get_scope_preference_map(self, user_id: UUID):
        return {}

    def was_slot_sent(self, user_id: UUID, task_id: UUID, slot_ts: datetime) -> bool:
        return False

    def mark_slot_sent(self, user_id: UUID, task_id: UUID, slot_ts: datetime) -> bool:
        self.sent.append((user_id, task_id, slot_ts))
        return True

    def create_notice(self, user_id: UUID, notice_type: str, title: str, message: str, payload: dict):
        self.notices.append({
            "user_id": user_id,
            "notice_type": notice_type,
            "title": title,
            "message": message,
            "payload": payload,
        })
        return uuid4()


class _ProjectClient:
    def __init__(self, batches: list[list[NotificationCandidate]]) -> None:
        self._batches = batches

    async def stream_candidates_batches(self, window_hours: int, past_hours: int):
        for batch in self._batches:
            yield batch

class _Publisher:
    def __init__(self) -> None:
        self.messages: list[dict] = []

    def publish(self, to: str, subject: str, body: str, key: str) -> None:
        self.messages.append({"to": to, "subject": subject, "body": body, "key": key})

    def close(self) -> None:
        return None


class _Renderer:
    def render(self, payload: dict) -> tuple[str, str]:
        return "Reminder", "Body"


class SchedulerScanTestCase(unittest.IsolatedAsyncioTestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.scheduler_module, _ = _load_scheduler_module()

    async def test_run_once_processes_candidates_from_streamed_batches(self) -> None:
        now = datetime.now(timezone.utc).replace(second=0, microsecond=0)
        first_user_id = uuid4()
        second_user_id = uuid4()
        slot = _Slot(id=uuid4(), hour=now.hour, minute=now.minute)
        repository = _Repository(first_user_id, slot)
        repository._global_settings[second_user_id] = SimpleNamespace(
            user_id=second_user_id,
            email_enabled=True,
            consent_granted=True,
            timezone="UTC",
            delivery_hour=slot.hour,
            delivery_slot_id=slot.id,
            updated_at=datetime.now(timezone.utc),
        )
        publisher = _Publisher()

        batches = [[
            NotificationCandidate(
                user_id=first_user_id,
                email="first@example.com",
                project_id=uuid4(),
                project_title="Project",
                board_id=uuid4(),
                board_title="Board",
                task_id=uuid4(),
                task_title="First task",
                due_at=now,
            ),
            NotificationCandidate(
                user_id=second_user_id,
                email="second@example.com",
                project_id=uuid4(),
                project_title="Project",
                board_id=uuid4(),
                board_title="Board",
                task_id=uuid4(),
                task_title="Second task",
                due_at=now,
            ),
        ]]

        scheduler = self.scheduler_module.NotificationScheduler(
            repository=repository,
            project_client=_ProjectClient(batches),
            publisher=publisher,
            renderer=_Renderer(),
            interval_minutes=60,
            window_hours=48,
            past_hours=24,
            frontend_base_url="https://frontend.local",
        )

        await scheduler.run_once()

        self.assertEqual(len(publisher.messages), 2)
        self.assertEqual([item["to"] for item in publisher.messages], ["first@example.com", "second@example.com"])
        self.assertEqual([item["key"] for item in publisher.messages], [str(first_user_id), str(second_user_id)])
        self.assertEqual(len(repository.sent), 2)
        self.assertEqual(len(repository.notices), 2)
        self.assertEqual([item["notice_type"] for item in repository.notices], ["task-reminder", "task-reminder"])
        self.assertEqual(repository.sent[0][0], first_user_id)
        self.assertEqual(repository.sent[1][0], second_user_id)

    async def test_run_once_marks_and_creates_notice_when_email_publish_fails(self) -> None:
        now = datetime.now(timezone.utc).replace(second=0, microsecond=0)
        user_id = uuid4()
        slot = _Slot(id=uuid4(), hour=now.hour, minute=now.minute)
        repository = _Repository(user_id, slot)

        class FailingPublisher(_Publisher):
            def publish(self, to: str, subject: str, body: str, key: str) -> None:
                raise RuntimeError("kafka unavailable")

        scheduler = self.scheduler_module.NotificationScheduler(
            repository=repository,
            project_client=_ProjectClient([[
                NotificationCandidate(
                    user_id=user_id,
                    email="user@example.com",
                    project_id=uuid4(),
                    project_title="Project",
                    board_id=uuid4(),
                    board_title="Board",
                    task_id=uuid4(),
                    task_title="Task",
                    due_at=now,
                ),
            ]]),
            publisher=FailingPublisher(),
            renderer=_Renderer(),
            interval_minutes=60,
            window_hours=48,
            past_hours=24,
            frontend_base_url="https://frontend.local",
        )

        await scheduler.run_once()

        self.assertEqual(len(repository.sent), 1)
        self.assertEqual(len(repository.notices), 1)
        self.assertEqual(repository.notices[0]["notice_type"], "task-reminder")

    async def test_run_once_creates_notice_without_email_delivery_when_candidate_has_no_email(self) -> None:
        now = datetime.now(timezone.utc).replace(second=0, microsecond=0)
        user_id = uuid4()
        slot = _Slot(id=uuid4(), hour=now.hour, minute=now.minute)
        repository = _Repository(user_id, slot)
        publisher = _Publisher()

        scheduler = self.scheduler_module.NotificationScheduler(
            repository=repository,
            project_client=_ProjectClient([[
                NotificationCandidate(
                    user_id=user_id,
                    email="",
                    project_id=uuid4(),
                    project_title="Project",
                    board_id=uuid4(),
                    board_title="Board",
                    task_id=uuid4(),
                    task_title="Task",
                    due_at=now,
                ),
            ]]),
            publisher=publisher,
            renderer=_Renderer(),
            interval_minutes=60,
            window_hours=48,
            past_hours=24,
            frontend_base_url="https://frontend.local",
        )

        await scheduler.run_once()

        self.assertEqual(len(repository.sent), 1)
        self.assertEqual(len(repository.notices), 1)
        self.assertEqual(len(publisher.messages), 0)
        self.assertEqual(repository.notices[0]["notice_type"], "task-reminder")


if __name__ == "__main__":
    unittest.main()
