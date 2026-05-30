from __future__ import annotations

import logging
from contextlib import asynccontextmanager

from dotenv import load_dotenv
from fastapi import FastAPI
import uvicorn

from .api import build_router
from .config import Settings
from .database import NotificationRepository
from .email_publisher import EmailKafkaPublisher
from .project_client import ProjectServiceClient
from .scheduler import NotificationScheduler
from .template_renderer import EmailTemplateRenderer
from .user_sso import UserSSOAuthClient


load_dotenv()
settings = Settings.from_env()

logging.basicConfig(
    level=settings.log_level.upper(),
    format="%(asctime)s %(levelname)s %(name)s: %(message)s",
)
logger = logging.getLogger("notification_service")

repository = NotificationRepository(
    postgres_dsn=settings.postgres_dsn,
    default_timezone=settings.default_timezone,
    default_delivery_hour=settings.default_delivery_hour,
    default_delivery_slots=settings.delivery_slots,
)
user_auth_client = UserSSOAuthClient(
    base_url=settings.user_service_base_url,
    timeout_seconds=settings.user_service_timeout_seconds,
)
project_client = ProjectServiceClient(
    target=settings.project_service_grpc_target,
    internal_token=settings.project_service_internal_token,
    batch_size=settings.project_service_grpc_batch_size,
    timeout_seconds=settings.project_service_grpc_timeout_seconds,
)
email_publisher = EmailKafkaPublisher(
    bootstrap_servers=settings.email_kafka_bootstrap_servers,
    schema_registry_url=settings.schema_registry_url,
    topic=settings.email_topic,
    retries=settings.kafka_producer_retries,
    delivery_timeout_ms=settings.kafka_delivery_timeout_ms,
    request_timeout_ms=settings.kafka_request_timeout_ms,
    linger_ms=settings.kafka_linger_ms,
    batch_size=settings.kafka_batch_size,
    max_request_size=settings.kafka_max_request_size,
    retry_backoff_ms=settings.kafka_retry_backoff_ms,
)
template_renderer = EmailTemplateRenderer()
scheduler = NotificationScheduler(
    repository=repository,
    project_client=project_client,
    publisher=email_publisher,
    renderer=template_renderer,
    interval_minutes=settings.scan_interval_minutes,
    window_hours=settings.scan_window_hours,
    past_hours=settings.scan_past_hours,
    frontend_base_url=settings.frontend_base_url,
)


@asynccontextmanager
async def lifespan(_: FastAPI):
    repository.migrate()
    scheduler.start()
    logger.info(
        "notification-service started: interval=%smin window=%sh past=%sh",
        settings.scan_interval_minutes,
        settings.scan_window_hours,
        settings.scan_past_hours,
    )
    try:
        yield
    finally:
        await scheduler.stop()
        logger.info("notification-service stopped")


app = FastAPI(
    title="Notification Service",
    version="1.0.0",
    lifespan=lifespan,
)
app.include_router(
    build_router(
        repository,
        scheduler,
        email_publisher,
        user_auth_client,
        settings.admin_token,
        settings.admin_panel_signing_secret,
    )
)


if __name__ == "__main__":
    uvicorn.run(
        app,
        host=settings.http_host,
        port=settings.http_port,
    )
