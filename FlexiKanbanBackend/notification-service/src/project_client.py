from __future__ import annotations

import logging
from collections.abc import AsyncIterator
from datetime import timezone
from uuid import UUID

import grpc

from .models import NotificationCandidate
from .proto.notification.v1 import notification_pb2, notification_pb2_grpc

logger = logging.getLogger("notification_service.project_client")


class ProjectServiceClient:
    def __init__(self, target: str, internal_token: str, batch_size: int = 500, timeout_seconds: int = 60) -> None:
        self._target = target.strip()
        self._internal_token = internal_token.strip()
        self._batch_size = max(batch_size, 1)
        self._timeout_seconds = max(timeout_seconds, 1)
        self._channel_options = (
            ("grpc.max_receive_message_length", 64 * 1024 * 1024),
            ("grpc.max_send_message_length", 8 * 1024 * 1024),
        )

    async def stream_candidates_batches(
        self,
        window_hours: int,
        past_hours: int,
    ) -> AsyncIterator[list[NotificationCandidate]]:
        if self._internal_token == "":
            logger.warning("PROJECT_SERVICE_INTERNAL_TOKEN is empty, candidates fetch is skipped")
            return

        request = notification_pb2.StreamNotificationCandidatesRequest(
            window_hours=window_hours,
            past_hours=past_hours,
            batch_size=self._batch_size,
        )
        metadata = (("x-internal-token", self._internal_token),)

        async with grpc.aio.insecure_channel(self._target, options=self._channel_options) as channel:
            stub = notification_pb2_grpc.NotificationCandidatesServiceStub(channel)
            call = stub.StreamCandidates(request, metadata=metadata, timeout=self._timeout_seconds)
            async for response in call:
                batch = [self._candidate_from_proto(item) for item in response.candidates]
                if batch:
                    yield batch

    def _candidate_from_proto(self, item: notification_pb2.NotificationCandidate) -> NotificationCandidate:
        due_at = item.due_at.ToDatetime(tzinfo=timezone.utc)
        return NotificationCandidate(
            user_id=UUID(item.user_id),
            email=item.email,
            project_id=UUID(item.project_id),
            project_title=item.project_title,
            project_notify_before=_optional_str(item.project_notify_before),
            board_id=UUID(item.board_id),
            board_title=item.board_title,
            board_notify_before=_optional_str(item.board_notify_before),
            column_id=_optional_uuid(item.column_id),
            column_title=_optional_str(item.column_title),
            column_notify_before=_optional_str(item.column_notify_before),
            task_id=UUID(item.task_id),
            task_title=item.task_title,
            task_notify_before=_optional_str(item.task_notify_before),
            due_at=due_at,
        )


def _optional_str(value: str) -> str | None:
    candidate = value.strip()
    if candidate == "":
        return None
    return candidate


def _optional_uuid(value: str) -> UUID | None:
    candidate = value.strip()
    if candidate == "":
        return None
    return UUID(candidate)
