from __future__ import annotations

import hashlib
import hmac
import asyncio
import time
from datetime import datetime, timezone
from uuid import UUID

from fastapi import APIRouter, Header, HTTPException

from .database import NotificationRepository
from .email_publisher import EmailKafkaPublisher
from .models import (
    AdminNoticeCreateIn,
    AdminNoticeCreateOut,
    DeliveryGridOut,
    DeliverySlotIn,
    DeliverySlotOut,
    GlobalSettingsIn,
    GlobalSettingsOut,
    MarketingSendIn,
    MarketingSendOut,
    ScopePreferenceIn,
    UserNoticeOut,
    UserNotificationSettingsOut,
    VALID_SCOPES,
)
from .scheduler import NotificationScheduler
from .user_sso import AuthenticatedUser, UserSSOAuthClient, UserSSOAuthError


ADMIN_PANEL_SOURCE = "admin-panel"
ADMIN_PANEL_ALLOWED_ROLES = {"admin", "owner"}
ADMIN_PANEL_MAX_SKEW_SECONDS = 300


def _build_admin_panel_payload(email: str, role: str, timestamp: str) -> str:
    return "\n".join((ADMIN_PANEL_SOURCE, email, role, timestamp))


def _require_admin_panel_attestation(
    signing_secret: str,
    panel_source: str | None,
    panel_email: str | None,
    panel_role: str | None,
    panel_timestamp: str | None,
    panel_signature: str | None,
) -> None:
    secret = signing_secret.strip()
    if secret == "":
        raise HTTPException(status_code=503, detail="notification admin-panel signing secret is not configured")

    if (panel_source or "").strip().lower() != ADMIN_PANEL_SOURCE:
        raise HTTPException(status_code=403, detail="admin-panel attestation is required")

    email = (panel_email or "").strip().lower()
    if email == "":
        raise HTTPException(status_code=403, detail="admin-panel email is required")

    role = (panel_role or "").strip().lower()
    if role not in ADMIN_PANEL_ALLOWED_ROLES:
        raise HTTPException(status_code=403, detail="admin-panel role must be admin or owner")

    timestamp_raw = (panel_timestamp or "").strip()
    try:
        timestamp = int(timestamp_raw)
    except ValueError as exc:
        raise HTTPException(status_code=403, detail="invalid admin-panel timestamp") from exc
    if abs(int(time.time()) - timestamp) > ADMIN_PANEL_MAX_SKEW_SECONDS:
        raise HTTPException(status_code=403, detail="stale admin-panel attestation")

    provided_signature = (panel_signature or "").strip().lower()
    if provided_signature == "":
        raise HTTPException(status_code=403, detail="admin-panel signature is required")

    expected_signature = hmac.new(
        secret.encode("utf-8"),
        _build_admin_panel_payload(email, role, timestamp_raw).encode("utf-8"),
        hashlib.sha256,
    ).hexdigest()
    if not hmac.compare_digest(provided_signature, expected_signature):
        raise HTTPException(status_code=403, detail="invalid admin-panel signature")


def build_router(
    repo: NotificationRepository,
    scheduler: NotificationScheduler,
    publisher: EmailKafkaPublisher,
    user_auth_client: UserSSOAuthClient,
    admin_token: str,
    admin_panel_signing_secret: str,
) -> APIRouter:
    router = APIRouter()

    def require_admin(provided_token: str | None) -> None:
        configured = admin_token.strip()
        if configured == "":
            raise HTTPException(status_code=503, detail="notification admin token is not configured")
        if (provided_token or "").strip() != configured:
            raise HTTPException(status_code=403, detail="invalid admin token")

    def require_admin_request(
        provided_token: str | None,
        panel_source: str | None,
        panel_email: str | None,
        panel_role: str | None,
        panel_timestamp: str | None,
        panel_signature: str | None,
    ) -> None:
        require_admin(provided_token)
        _require_admin_panel_attestation(
            admin_panel_signing_secret,
            panel_source,
            panel_email,
            panel_role,
            panel_timestamp,
            panel_signature,
        )

    def require_authenticated_user(authorization: str | None) -> AuthenticatedUser:
        try:
            return user_auth_client.authenticate(authorization)
        except UserSSOAuthError as exc:
            raise HTTPException(status_code=exc.status_code, detail=str(exc)) from exc

    def require_same_user(auth_user: AuthenticatedUser, user_id: UUID) -> None:
        if auth_user.user_id != user_id:
            raise HTTPException(status_code=403, detail="token user does not match requested user")

    def require_dispatch_operator(auth_user: AuthenticatedUser) -> None:
        if not (auth_user.has_role("admin") or auth_user.has_role("owner")):
            raise HTTPException(status_code=403, detail="admin role is required to run notification dispatch")

    def slot_out(slot) -> DeliverySlotOut:
        return DeliverySlotOut(
            id=slot.id,
            hour=slot.hour,
            minute=slot.minute,
            label=slot.label,
            created_at=slot.created_at,
            updated_at=slot.updated_at,
        )

    @router.get("/health")
    async def health() -> dict:
        return {
            "status": "ok",
            "service": "notification-service",
            "time": datetime.now(timezone.utc).isoformat(),
        }

    @router.get("/api/notifications/settings/grid", response_model=DeliveryGridOut)
    async def get_delivery_grid(authorization: str | None = Header(default=None)) -> DeliveryGridOut:
        require_authenticated_user(authorization)
        slots = repo.list_delivery_slots()
        return DeliveryGridOut(slots=[slot_out(slot) for slot in slots], total=len(slots))

    @router.put("/api/notifications/settings/global", response_model=GlobalSettingsOut)
    async def upsert_global_settings(
        payload: GlobalSettingsIn,
        authorization: str | None = Header(default=None),
    ) -> GlobalSettingsOut:
        auth_user = require_authenticated_user(authorization)
        require_same_user(auth_user, payload.user_id)
        try:
            record = repo.upsert_global_settings(
                user_id=payload.user_id,
                email_enabled=payload.email_enabled,
                consent_granted=payload.consent_granted,
                timezone=payload.timezone,
                delivery_hour=payload.delivery_hour,
                delivery_slot_id=payload.delivery_slot_id,
            )
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        return GlobalSettingsOut(
            user_id=record.user_id,
            email_enabled=record.email_enabled,
            consent_granted=record.consent_granted,
            timezone=record.timezone,
            delivery_hour=record.delivery_hour,
            delivery_slot_id=record.delivery_slot_id,
            updated_at=record.updated_at,
        )

    @router.get("/api/notifications/settings/{user_id}", response_model=UserNotificationSettingsOut)
    async def get_settings(
        user_id: UUID,
        authorization: str | None = Header(default=None),
    ) -> UserNotificationSettingsOut:
        auth_user = require_authenticated_user(authorization)
        require_same_user(auth_user, user_id)
        global_settings = repo.get_global_settings(user_id)
        scope_settings = repo.list_scope_preferences(user_id)
        return UserNotificationSettingsOut(
            global_settings=GlobalSettingsOut(
                user_id=global_settings.user_id,
                email_enabled=global_settings.email_enabled,
                consent_granted=global_settings.consent_granted,
                timezone=global_settings.timezone,
                delivery_hour=global_settings.delivery_hour,
                delivery_slot_id=global_settings.delivery_slot_id,
                updated_at=global_settings.updated_at,
            ),
            scope_preferences=scope_settings,
        )

    @router.put("/api/notifications/settings/{scope_type}/{scope_id}")
    async def upsert_scope_preference(
        scope_type: str,
        scope_id: UUID,
        payload: ScopePreferenceIn,
        authorization: str | None = Header(default=None),
    ) -> dict:
        auth_user = require_authenticated_user(authorization)
        require_same_user(auth_user, payload.user_id)
        if scope_type not in VALID_SCOPES:
            raise HTTPException(status_code=400, detail=f"scope_type must be one of: {', '.join(VALID_SCOPES)}")
        try:
            out = repo.upsert_scope_preference(
                user_id=payload.user_id,
                scope_type=scope_type,
                scope_id=scope_id,
                email_enabled=payload.email_enabled,
                delivery_hour=payload.delivery_hour,
                delivery_slot_id=payload.delivery_slot_id,
            )
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        return out.model_dump()

    @router.delete("/api/notifications/settings/{scope_type}/{scope_id}")
    async def delete_scope_preference(
        scope_type: str,
        scope_id: UUID,
        user_id: UUID,
        authorization: str | None = Header(default=None),
    ) -> dict:
        auth_user = require_authenticated_user(authorization)
        require_same_user(auth_user, user_id)
        if scope_type not in VALID_SCOPES:
            raise HTTPException(status_code=400, detail=f"scope_type must be one of: {', '.join(VALID_SCOPES)}")
        deleted = repo.delete_scope_preference(user_id=user_id, scope_type=scope_type, scope_id=scope_id)
        return {"deleted": deleted}

    @router.get("/api/notifications/notices/{user_id}")
    async def get_user_notices(
        user_id: UUID,
        only_active: bool = True,
        authorization: str | None = Header(default=None),
    ) -> dict:
        auth_user = require_authenticated_user(authorization)
        require_same_user(auth_user, user_id)
        notices = repo.list_user_notices(user_id, only_active=only_active)
        return {
            "user_id": str(user_id),
            "notices": [
                UserNoticeOut(
                    id=notice.id,
                    notice_type=notice.notice_type,
                    title=notice.title,
                    message=notice.message,
                    payload=notice.payload,
                    created_at=notice.created_at,
                    acknowledged_at=notice.acknowledged_at,
                ).model_dump()
                for notice in notices
            ],
            "total": len(notices),
        }

    @router.post("/api/notifications/notices/{notice_id}/ack")
    async def ack_user_notice(
        notice_id: UUID,
        user_id: UUID,
        authorization: str | None = Header(default=None),
    ) -> dict:
        auth_user = require_authenticated_user(authorization)
        require_same_user(auth_user, user_id)
        acknowledged = repo.acknowledge_notice(user_id=user_id, notice_id=notice_id)
        return {"acknowledged": acknowledged}

    @router.get("/api/notifications/admin/grid", response_model=DeliveryGridOut)
    async def admin_get_delivery_grid(
        x_admin_token: str | None = Header(default=None),
        x_admin_panel: str | None = Header(default=None),
        x_admin_panel_email: str | None = Header(default=None),
        x_admin_panel_role: str | None = Header(default=None),
        x_admin_panel_timestamp: str | None = Header(default=None),
        x_admin_panel_signature: str | None = Header(default=None),
    ) -> DeliveryGridOut:
        require_admin_request(
            x_admin_token,
            x_admin_panel,
            x_admin_panel_email,
            x_admin_panel_role,
            x_admin_panel_timestamp,
            x_admin_panel_signature,
        )
        slots = repo.list_delivery_slots()
        return DeliveryGridOut(slots=[slot_out(slot) for slot in slots], total=len(slots))

    @router.post("/api/notifications/admin/grid", response_model=DeliverySlotOut)
    async def admin_create_delivery_slot(
        payload: DeliverySlotIn,
        x_admin_token: str | None = Header(default=None),
        x_admin_panel: str | None = Header(default=None),
        x_admin_panel_email: str | None = Header(default=None),
        x_admin_panel_role: str | None = Header(default=None),
        x_admin_panel_timestamp: str | None = Header(default=None),
        x_admin_panel_signature: str | None = Header(default=None),
    ) -> DeliverySlotOut:
        require_admin_request(
            x_admin_token,
            x_admin_panel,
            x_admin_panel_email,
            x_admin_panel_role,
            x_admin_panel_timestamp,
            x_admin_panel_signature,
        )
        try:
            slot = repo.create_delivery_slot(payload.hour, payload.minute, payload.label.strip())
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        return slot_out(slot)

    @router.put("/api/notifications/admin/grid/{slot_id}", response_model=DeliverySlotOut)
    async def admin_update_delivery_slot(
        slot_id: UUID,
        payload: DeliverySlotIn,
        x_admin_token: str | None = Header(default=None),
        x_admin_panel: str | None = Header(default=None),
        x_admin_panel_email: str | None = Header(default=None),
        x_admin_panel_role: str | None = Header(default=None),
        x_admin_panel_timestamp: str | None = Header(default=None),
        x_admin_panel_signature: str | None = Header(default=None),
    ) -> DeliverySlotOut:
        require_admin_request(
            x_admin_token,
            x_admin_panel,
            x_admin_panel_email,
            x_admin_panel_role,
            x_admin_panel_timestamp,
            x_admin_panel_signature,
        )
        try:
            slot = repo.update_delivery_slot(slot_id, payload.hour, payload.minute, payload.label.strip())
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        return slot_out(slot)

    @router.delete("/api/notifications/admin/grid/{slot_id}")
    async def admin_delete_delivery_slot(
        slot_id: UUID,
        x_admin_token: str | None = Header(default=None),
        x_admin_panel: str | None = Header(default=None),
        x_admin_panel_email: str | None = Header(default=None),
        x_admin_panel_role: str | None = Header(default=None),
        x_admin_panel_timestamp: str | None = Header(default=None),
        x_admin_panel_signature: str | None = Header(default=None),
    ) -> dict:
        require_admin_request(
            x_admin_token,
            x_admin_panel,
            x_admin_panel_email,
            x_admin_panel_role,
            x_admin_panel_timestamp,
            x_admin_panel_signature,
        )
        try:
            return repo.delete_delivery_slot(slot_id)
        except ValueError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

    @router.post("/api/notifications/admin/marketing/send", response_model=MarketingSendOut)
    async def admin_send_marketing(
        payload: MarketingSendIn,
        x_admin_token: str | None = Header(default=None),
        x_admin_panel: str | None = Header(default=None),
        x_admin_panel_email: str | None = Header(default=None),
        x_admin_panel_role: str | None = Header(default=None),
        x_admin_panel_timestamp: str | None = Header(default=None),
        x_admin_panel_signature: str | None = Header(default=None),
    ) -> MarketingSendOut:
        require_admin_request(
            x_admin_token,
            x_admin_panel,
            x_admin_panel_email,
            x_admin_panel_role,
            x_admin_panel_timestamp,
            x_admin_panel_signature,
        )
        recipients = []
        seen: set[str] = set()
        for item in payload.recipients:
            email = str(item or "").strip().lower()
            if not email or email in seen:
                continue
            seen.add(email)
            recipients.append(email)
        if not recipients:
            raise HTTPException(status_code=400, detail="No recipients provided")

        failed: list[dict] = []
        sent_count = 0
        for recipient in recipients:
            try:
                publisher.publish(
                    to=recipient,
                    subject=payload.subject,
                    body=payload.body,
                    key=payload.key or "marketing-broadcast",
                )
                sent_count += 1
            except Exception as exc:
                failed.append({"recipient": recipient, "error": str(exc)})

        return MarketingSendOut(
            recipients_total=len(recipients),
            sent_count=sent_count,
            failed_count=len(failed),
            failed=failed,
        )

    @router.post("/api/notifications/admin/notices", response_model=AdminNoticeCreateOut)
    async def admin_create_notice(
        payload: AdminNoticeCreateIn,
        x_admin_token: str | None = Header(default=None),
        x_admin_panel: str | None = Header(default=None),
        x_admin_panel_email: str | None = Header(default=None),
        x_admin_panel_role: str | None = Header(default=None),
        x_admin_panel_timestamp: str | None = Header(default=None),
        x_admin_panel_signature: str | None = Header(default=None),
    ) -> AdminNoticeCreateOut:
        require_admin_request(
            x_admin_token,
            x_admin_panel,
            x_admin_panel_email,
            x_admin_panel_role,
            x_admin_panel_timestamp,
            x_admin_panel_signature,
        )
        notice_id = repo.create_notice(
            user_id=payload.user_id,
            notice_type=payload.notice_type.strip(),
            title=payload.title.strip(),
            message=payload.message.strip(),
            payload=payload.payload,
        )
        return AdminNoticeCreateOut(
            notice_id=notice_id,
            user_id=payload.user_id,
            notice_type=payload.notice_type.strip(),
            created=True,
        )

    @router.post("/api/notifications/dispatch/run")
    def run_dispatch(authorization: str | None = Header(default=None)) -> dict:
        auth_user = require_authenticated_user(authorization)
        require_dispatch_operator(auth_user)
        asyncio.run(scheduler.run_once())
        return {"status": "queued"}

    return router
