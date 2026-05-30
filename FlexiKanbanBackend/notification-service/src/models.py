from __future__ import annotations

from datetime import datetime
from typing import Optional
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field

VALID_SCOPES = ("project", "board", "column", "task")


class GlobalSettingsIn(BaseModel):
    user_id: UUID
    email_enabled: bool
    consent_granted: bool
    timezone: str = Field(min_length=1, max_length=100)
    delivery_hour: Optional[int] = Field(default=None, ge=0, le=23)
    delivery_slot_id: Optional[UUID] = None


class ScopePreferenceIn(BaseModel):
    user_id: UUID
    email_enabled: bool
    delivery_hour: Optional[int] = Field(default=None, ge=0, le=23)
    delivery_slot_id: Optional[UUID] = None


class ScopePreferenceOut(BaseModel):
    scope_type: str
    scope_id: UUID
    email_enabled: bool
    delivery_hour: Optional[int] = None
    delivery_slot_id: Optional[UUID] = None


class GlobalSettingsOut(BaseModel):
    user_id: UUID
    email_enabled: bool
    consent_granted: bool
    timezone: str
    delivery_hour: int
    delivery_slot_id: UUID
    updated_at: datetime


class UserNotificationSettingsOut(BaseModel):
    global_settings: GlobalSettingsOut
    scope_preferences: list[ScopePreferenceOut]


class DeliverySlotIn(BaseModel):
    hour: int = Field(ge=0, le=23)
    minute: int = Field(ge=0, le=59)
    label: str = Field(min_length=1, max_length=100)


class DeliverySlotOut(BaseModel):
    id: UUID
    hour: int
    minute: int
    label: str
    created_at: datetime
    updated_at: datetime


class DeliveryGridOut(BaseModel):
    slots: list[DeliverySlotOut]
    total: int


class UserNoticeOut(BaseModel):
    id: UUID
    notice_type: str
    title: str
    message: str
    payload: dict
    created_at: datetime
    acknowledged_at: Optional[datetime] = None


class AdminNoticeCreateIn(BaseModel):
    user_id: UUID
    notice_type: str = Field(min_length=1, max_length=120)
    title: str = Field(min_length=1, max_length=300)
    message: str = Field(min_length=1, max_length=5000)
    payload: dict = Field(default_factory=dict)


class AdminNoticeCreateOut(BaseModel):
    notice_id: UUID
    user_id: UUID
    notice_type: str
    created: bool


class MarketingSendIn(BaseModel):
    recipients: list[str]
    subject: str = Field(min_length=1, max_length=300)
    body: str = Field(min_length=1, max_length=50000)
    key: Optional[str] = Field(default=None, max_length=200)


class MarketingSendOut(BaseModel):
    recipients_total: int
    sent_count: int
    failed_count: int
    failed: list[dict]


class NotificationCandidate(BaseModel):
    model_config = ConfigDict(extra="ignore")

    user_id: UUID
    email: str
    project_id: UUID
    project_title: str
    project_notify_before: Optional[str] = None
    board_id: UUID
    board_title: str
    board_notify_before: Optional[str] = None
    column_id: Optional[UUID] = None
    column_title: Optional[str] = None
    column_notify_before: Optional[str] = None
    task_id: UUID
    task_title: str
    task_notify_before: Optional[str] = None
    due_at: datetime
