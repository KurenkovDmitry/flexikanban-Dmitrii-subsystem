import os
from dataclasses import dataclass


def _env(name: str, default: str) -> str:
    value = os.getenv(name, "").strip()
    if value == "":
        return default
    return value


def _env_int(name: str, default: int, minimum: int, maximum: int) -> int:
    raw = os.getenv(name, "").strip()
    if raw == "":
        return default
    try:
        value = int(raw)
    except ValueError:
        return default
    if value < minimum:
        return minimum
    if value > maximum:
        return maximum
    return value


def _parse_slots(raw: str) -> list[tuple[int, int]]:
    result: list[tuple[int, int]] = []
    seen: set[tuple[int, int]] = set()
    for item in raw.split(","):
        candidate = item.strip()
        if candidate == "":
            continue
        parts = candidate.split(":")
        if len(parts) == 1:
            hour_raw = parts[0]
            minute_raw = "0"
        elif len(parts) == 2:
            hour_raw, minute_raw = parts
        else:
            continue
        try:
            hour = int(hour_raw)
            minute = int(minute_raw)
        except ValueError:
            continue
        if hour < 0 or hour > 23 or minute < 0 or minute > 59:
            continue
        key = (hour, minute)
        if key in seen:
            continue
        seen.add(key)
        result.append(key)
    if result:
        return result
    # default: each hour between 09:00 and 21:00
    return [(h, 0) for h in range(9, 22)]


@dataclass(frozen=True)
class Settings:
    http_host: str
    http_port: int
    postgres_dsn: str
    user_service_base_url: str
    user_service_timeout_seconds: int
    project_service_grpc_target: str
    project_service_internal_token: str
    project_service_grpc_batch_size: int
    project_service_grpc_timeout_seconds: int
    scan_interval_minutes: int
    scan_window_hours: int
    scan_past_hours: int
    default_delivery_hour: int
    default_timezone: str
    delivery_slots: list[tuple[int, int]]
    frontend_base_url: str
    admin_token: str
    admin_panel_signing_secret: str
    email_topic: str
    email_kafka_bootstrap_servers: str
    schema_registry_url: str
    kafka_producer_retries: int
    kafka_delivery_timeout_ms: int
    kafka_request_timeout_ms: int
    kafka_linger_ms: int
    kafka_batch_size: int
    kafka_max_request_size: int
    kafka_retry_backoff_ms: int
    log_level: str

    @classmethod
    def from_env(cls) -> "Settings":
        return cls(
            http_host=_env("NOTIFICATION_HTTP_HOST", "0.0.0.0"),
            http_port=_env_int("NOTIFICATION_HTTP_PORT", 8088, 1, 65535),
            postgres_dsn=_env(
                "POSTGRES_DSN",
                "postgres://postgres:postgres@notification-service-db:5432/flexikanban_notifications?sslmode=disable",
            ),
            user_service_base_url=_env(
                "NOTIFICATION_USER_SERVICE_BASE_URL",
                _env("USER_SERVICE_BASE_URL", _env("AUTH_JWT_ISSUER", "http://user-service:8080")),
            ),
            user_service_timeout_seconds=_env_int("NOTIFICATION_USER_SERVICE_TIMEOUT_SECONDS", 5, 1, 120),
            project_service_grpc_target=_env("PROJECT_SERVICE_GRPC_TARGET", "project-service:9094"),
            project_service_internal_token=_env("PROJECT_SERVICE_INTERNAL_TOKEN", ""),
            project_service_grpc_batch_size=_env_int("PROJECT_SERVICE_GRPC_BATCH_SIZE", 500, 1, 5000),
            project_service_grpc_timeout_seconds=_env_int("PROJECT_SERVICE_GRPC_TIMEOUT_SECONDS", 60, 1, 600),
            scan_interval_minutes=_env_int("NOTIFICATION_SCAN_INTERVAL_MINUTES", 1, 1, 1440),
            scan_window_hours=_env_int("NOTIFICATION_SCAN_WINDOW_HOURS", 48, 1, 336),
            scan_past_hours=_env_int("NOTIFICATION_SCAN_PAST_HOURS", 24, 0, 168),
            default_delivery_hour=_env_int("NOTIFICATION_DEFAULT_DELIVERY_HOUR", 9, 0, 23),
            default_timezone=_env("NOTIFICATION_DEFAULT_TIMEZONE", "UTC"),
            delivery_slots=_parse_slots(_env("NOTIFICATION_DELIVERY_SLOTS", "09:00,10:00,11:00,12:00,13:00,14:00,15:00,16:00,17:00,18:00,19:00,20:00,21:00")),
            frontend_base_url=_env("FRONTEND_BASE_URL", "http://95.174.95.196"),
            admin_token=_env("NOTIFICATION_ADMIN_TOKEN", ""),
            admin_panel_signing_secret=_env("NOTIFICATION_ADMIN_PANEL_SIGNING_SECRET", _env("ADMIN_PANEL_REQUEST_SIGNING_SECRET", "")),
            email_topic=_env("KAFKA_EMAIL_TOPIC", "email-proto"),
            email_kafka_bootstrap_servers=_env("KAFKA_EMAIL_BOOTSTRAP_SERVERS", "kafka:9092"),
            schema_registry_url=_env("SCHEMA_REGISTRY_URL", "http://schema-registry:8081"),
            kafka_producer_retries=_env_int("NOTIFICATION_KAFKA_PRODUCER_RETRIES", 100, 1, 1_000_000),
            kafka_delivery_timeout_ms=_env_int("NOTIFICATION_KAFKA_DELIVERY_TIMEOUT_MS", 120000, 1000, 600000),
            kafka_request_timeout_ms=_env_int("NOTIFICATION_KAFKA_REQUEST_TIMEOUT_MS", 30000, 1000, 300000),
            kafka_linger_ms=_env_int("NOTIFICATION_KAFKA_LINGER_MS", 5, 0, 1000),
            kafka_batch_size=_env_int("NOTIFICATION_KAFKA_BATCH_SIZE", 32768, 1024, 1048576),
            kafka_max_request_size=_env_int("NOTIFICATION_KAFKA_MAX_REQUEST_SIZE", 1048576, 65536, 10485760),
            kafka_retry_backoff_ms=_env_int("NOTIFICATION_KAFKA_RETRY_BACKOFF_MS", 500, 1, 60000),
            log_level=_env("LOG_LEVEL", "INFO"),
        )
