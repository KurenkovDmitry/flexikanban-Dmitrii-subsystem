from __future__ import annotations

import sys
import asyncio
import unittest
from dataclasses import dataclass
from datetime import datetime, timezone as datetime_timezone
from types import ModuleType, SimpleNamespace
from uuid import UUID, uuid4

from fastapi import FastAPI
from fastapi.testclient import TestClient

from src.models import ScopePreferenceOut
from src.user_sso import AuthenticatedUser, UserSSOAuthError


def _install_api_dependency_stubs() -> None:
    database = ModuleType("src.database")
    database.NotificationRepository = object

    email_publisher = ModuleType("src.email_publisher")
    email_publisher.EmailKafkaPublisher = object

    scheduler = ModuleType("src.scheduler")
    scheduler.NotificationScheduler = object

    sys.modules.setdefault("src.database", database)
    sys.modules.setdefault("src.email_publisher", email_publisher)
    sys.modules.setdefault("src.scheduler", scheduler)


_install_api_dependency_stubs()

from src.api import build_router


@dataclass(frozen=True)
class _Slot:
    id: UUID
    hour: int
    minute: int
    label: str
    created_at: datetime
    updated_at: datetime


class _FakeRepo:
    def __init__(self) -> None:
        now = datetime.now(datetime_timezone.utc)
        self.slot = _Slot(uuid4(), 9, 0, "Morning", now, now)

    def list_delivery_slots(self):
        return [self.slot]

    def get_global_settings(self, user_id: UUID):
        return SimpleNamespace(
            user_id=user_id,
            email_enabled=True,
            consent_granted=True,
            timezone="UTC",
            delivery_hour=9,
            delivery_slot_id=self.slot.id,
            updated_at=datetime.now(datetime_timezone.utc),
        )

    def list_scope_preferences(self, user_id: UUID):
        return [
            ScopePreferenceOut(
                scope_type="project",
                scope_id=uuid4(),
                email_enabled=True,
                delivery_hour=9,
                delivery_slot_id=self.slot.id,
            )
        ]

    def upsert_global_settings(
        self,
        user_id: UUID,
        email_enabled: bool,
        consent_granted: bool,
        timezone: str,
        delivery_hour: int | None,
        delivery_slot_id: UUID | None,
    ):
        return SimpleNamespace(
            user_id=user_id,
            email_enabled=email_enabled,
            consent_granted=consent_granted,
            timezone=timezone,
            delivery_hour=delivery_hour or 9,
            delivery_slot_id=delivery_slot_id or self.slot.id,
            updated_at=datetime.now(datetime_timezone.utc),
        )


class _FakeScheduler:
    def __init__(self) -> None:
        self.runs = 0

    async def run_once(self) -> None:
        await asyncio.sleep(0)
        self.runs += 1


class _FakeAuthClient:
    def __init__(self, user: AuthenticatedUser):
        self.user = user

    def authenticate(self, authorization: str | None) -> AuthenticatedUser:
        if str(authorization or "").strip() == "":
            raise UserSSOAuthError("Authorization Bearer token is required", 401)
        return self.user


class NotificationAPIAuthTestCase(unittest.TestCase):
    def _client_for(self, user: AuthenticatedUser):
        app = FastAPI()
        self.scheduler = _FakeScheduler()
        app.include_router(
            build_router(
                _FakeRepo(),
                self.scheduler,
                object(),
                _FakeAuthClient(user),
                "admin-token",
                "signing-secret",
            )
        )
        return TestClient(app)

    def test_settings_grid_requires_authentication(self) -> None:
        client = self._client_for(
            AuthenticatedUser(user_id=uuid4(), email="user@example.com", roles=("ROLE_USER",))
        )

        response = client.get("/api/notifications/settings/grid")

        self.assertEqual(response.status_code, 401)

    def test_get_settings_rejects_foreign_user(self) -> None:
        auth_user = AuthenticatedUser(user_id=uuid4(), email="user@example.com", roles=("ROLE_USER",))
        client = self._client_for(auth_user)

        response = client.get(
            f"/api/notifications/settings/{uuid4()}",
            headers={"Authorization": "Bearer access-token"},
        )

        self.assertEqual(response.status_code, 403)

    def test_update_global_settings_accepts_same_user(self) -> None:
        auth_user = AuthenticatedUser(user_id=uuid4(), email="user@example.com", roles=("ROLE_USER",))
        client = self._client_for(auth_user)

        response = client.put(
            "/api/notifications/settings/global",
            headers={"Authorization": "Bearer access-token"},
            json={
                "user_id": str(auth_user.user_id),
                "email_enabled": True,
                "consent_granted": True,
                "timezone": "UTC",
                "delivery_hour": 9,
                "delivery_slot_id": None,
            },
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["user_id"], str(auth_user.user_id))

    def test_dispatch_run_requires_admin_role(self) -> None:
        client = self._client_for(
            AuthenticatedUser(user_id=uuid4(), email="user@example.com", roles=("ROLE_USER",))
        )

        response = client.post(
            "/api/notifications/dispatch/run",
            headers={"Authorization": "Bearer access-token"},
        )

        self.assertEqual(response.status_code, 403)
        self.assertEqual(self.scheduler.runs, 0)

    def test_dispatch_run_allows_admin_role(self) -> None:
        client = self._client_for(
            AuthenticatedUser(user_id=uuid4(), email="admin@example.com", roles=("ROLE_ADMIN",))
        )

        response = client.post(
            "/api/notifications/dispatch/run",
            headers={"Authorization": "Bearer access-token"},
        )

        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json(), {"status": "queued"})
        self.assertEqual(self.scheduler.runs, 1)


if __name__ == "__main__":
    unittest.main()
