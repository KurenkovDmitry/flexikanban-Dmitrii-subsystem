from __future__ import annotations

import unittest
from datetime import datetime, timezone
from uuid import uuid4

from pydantic import ValidationError

from src.models import DeliverySlotIn, MarketingSendIn, NotificationCandidate


class ModelsValidationTestCase(unittest.TestCase):
    def test_notification_candidate_ignores_extra_fields(self) -> None:
        candidate = NotificationCandidate.model_validate(
            {
                "user_id": str(uuid4()),
                "email": "user@example.com",
                "project_id": str(uuid4()),
                "project_title": "Project",
                "board_id": str(uuid4()),
                "board_title": "Board",
                "task_id": str(uuid4()),
                "task_title": "Task",
                "due_at": datetime.now(timezone.utc).isoformat(),
                "unexpected_field": "ignored",
            }
        )
        self.assertFalse(hasattr(candidate, "unexpected_field"))

    def test_delivery_slot_in_rejects_invalid_hour(self) -> None:
        with self.assertRaises(ValidationError):
            DeliverySlotIn(hour=24, minute=0, label="Late night")

    def test_marketing_send_requires_non_empty_subject(self) -> None:
        with self.assertRaises(ValidationError):
            MarketingSendIn(recipients=["u@example.com"], subject="", body="body")


if __name__ == "__main__":
    unittest.main()
