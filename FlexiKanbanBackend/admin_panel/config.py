"""Application-level configuration loading with validation."""

from __future__ import annotations

import os
import json
import re
from dataclasses import dataclass


@dataclass(frozen=True)
class AdminConfig:
    """Иммутабельная конфигурация админки."""

    admin_password: str
    api_generator_base: str
    frontend_public_base: str
    user_service_base: str
    email_service_base: str
    project_service_base: str
    project_internal_token: str | None
    user_internal_admin_role_token: str | None
    admin_request_signing_secret: str | None
    api_keys_token: str
    api_keys_view_token: str
    keys_section_enabled: bool
    secret_key: str
    owner_email: str
    owner_allowed_ips: tuple[str, ...]
    enforce_owner_ip_allowlist: bool
    admin_password_max_age_days: int
    state_db_dsn: str
    user_internal_api_token: str | None
    log_targets: dict[str, list[str]]
    loki_base_url: str | None
    loki_services: tuple[str, ...]
    loki_query_limit: int
    loki_query_window_minutes: int
    notification_service_base: str
    notification_admin_token: str | None
    moderation_service_base: str
    moderation_admin_api_key: str | None
    moderation_eod_hour: int
    moderation_eod_minute: int
    docs_search_redis_url: str | None
    docs_search_max_doc_chars: int
    grafana_url: str | None
    grafana_embed_url: str | None
    grafana_explore_url: str | None
    swagger_sources: tuple["SwaggerSource", ...]
    adminer_base_url: str
    adminer_public_url: str
    adminer_access_token: str | None
    adminer_connections: tuple["AdminerConnection", ...]


@dataclass(frozen=True)
class AdminerConnection:
    """Представление подключения к Adminer."""

    slug: str
    name: str
    driver: str
    server: str
    database: str
    username: str
    password: str
    url: str | None = None


@dataclass(frozen=True)
class SwaggerSource:
    """Описание конечной точки Swagger/OpenAPI для сервиса."""

    slug: str
    label: str
    ui_url: str | None
    spec_url: str | None


MIN_SECRET_LENGTH = 16
SLUG_RE = re.compile(r"[^a-z0-9]+")
DEFAULT_ADMINER_PUBLIC_URL = "/admin/db/adminer/"


def _require(name: str) -> str:
    value = os.getenv(name, "")
    if len(value) < MIN_SECRET_LENGTH:
        raise RuntimeError(f"{name} должен быть не короче {MIN_SECRET_LENGTH} символов")
    return value


def _env(*names: str, default: str = "") -> str:
    """Вернуть первое непустое значение из указанных переменных."""

    for name in names:
        if not name:
            continue
        value = os.getenv(name)
        if value:
            return value
    return default


def _url_env(*names: str, default: str | None = None) -> str | None:
    """Вернуть первый непустой URL (absolute или относительный)."""

    for name in names:
        if not name:
            continue
        value = (os.getenv(name) or "").strip()
        if value:
            return value
    return default


def _int_env(name: str, default: int, minimum: int = 1) -> int:
    """Прочитать int из env с безопасным fallback."""

    raw = (os.getenv(name) or "").strip()
    if not raw:
        return default
    try:
        value = int(raw)
    except ValueError:
        return default
    if value < minimum:
        return default
    return value


def _clamp_int(value: int, minimum: int, maximum: int) -> int:
    if value < minimum:
        return minimum
    if value > maximum:
        return maximum
    return value


def _bool_env(name: str, default: bool = False) -> bool:
    """Прочитать bool из env."""

    raw = (os.getenv(name) or "").strip().lower()
    if not raw:
        return default
    return raw in {"1", "true", "yes", "on"}


def _public_url(value: str, default: str) -> str:
    """Нормализовать URL/путь, пригодный для вставки в браузер."""

    candidate = (value or "").strip() or default
    if candidate.startswith(("http://", "https://")):
        return candidate
    if not candidate.startswith("/"):
        candidate = f"/{candidate}"
    return candidate


def _is_adminer_placeholder(value: str) -> bool:
    """Проверить, что URL указывает на legacy-маршрут Adminer."""

    candidate = (value or "").strip().lower()
    if not candidate:
        return True
    if candidate == "/adminer/" or candidate.startswith("/adminer/"):
        return True
    if candidate == "/admin/adminer/":
        return True
    if "admin/adminer" in candidate:
        return True
    return False


def load_config() -> AdminConfig:
    """Считать переменные окружения и вернуть объект конфигурации панели."""

    admin_password = _require("ADMIN_PANEL_PASSWORD")
    api_keys_token = _require("API_KEYS_ADMIN_TOKEN")
    api_keys_view_token = os.getenv("API_KEYS_VIEW_TOKEN") or api_keys_token
    if len(api_keys_view_token) < MIN_SECRET_LENGTH:
        raise RuntimeError(
            "API_KEYS_VIEW_TOKEN должен быть не короче 16 символов (или не задавайте его для использования API_KEYS_ADMIN_TOKEN)"
        )
    api_generator_base = os.getenv("API_GENERATOR_BASE", "http://api-generator:5000")
    frontend_public_base = _public_url(os.getenv("ADMIN_PANEL_FRONTEND_PUBLIC_BASE"), "/admin/app/")
    user_service_base = os.getenv("USER_SERVICE_BASE_URL", "http://user-service:8080").strip() or "http://user-service:8080"
    email_service_base = _env(
        "EMAIL_SERVICE_BASE",
        "EMAIL_SERVICE_BASE_URL",
        default="http://email-service:8081",
    ).strip() or "http://email-service:8081"
    project_service_base = os.getenv("PROJECT_SERVICE_BASE_URL", "http://project-service:8082").strip() or "http://project-service:8082"
    project_internal_token = (
        os.getenv("PROJECT_AUTH_INTERNAL_TOKEN")
        or os.getenv("PROJECT_INTERNAL_TOKEN")
        or ""
    ).strip() or None
    user_internal_admin_role_token = (
        os.getenv("USER_INTERNAL_ADMIN_ROLE_TOKEN")
        or os.getenv("USER_ADMIN_ROLE_TOKEN")
        or ""
    ).strip() or None
    admin_request_signing_secret = (
        os.getenv("ADMIN_PANEL_REQUEST_SIGNING_SECRET")
        or os.getenv("ADMIN_REQUEST_SIGNING_SECRET")
        or ""
    ).strip() or None
    adminer_base_url = _public_url(os.getenv("ADMINER_BASE_URL"), "/admin/db/adminer/")
    adminer_public_url_raw = (os.getenv("ADMINER_PUBLIC_URL") or "").strip()
    if _is_adminer_placeholder(adminer_public_url_raw):
        adminer_public_url_raw = DEFAULT_ADMINER_PUBLIC_URL
    adminer_public_url = _public_url(adminer_public_url_raw, adminer_base_url)
    adminer_access_token = os.getenv("ADMINER_ACCESS_TOKEN")
    adminer_connections = _load_adminer_connections()
    secret_key = os.getenv("ADMIN_PANEL_SECRET_KEY") or _require("ADMIN_PANEL_PASSWORD")
    owner_email = (os.getenv("ADMIN_PANEL_OWNER_EMAIL") or "flexikanban@gmail.com").strip().lower()
    owner_allowed_ips = tuple(
        ip.strip()
        for ip in (os.getenv("ADMIN_PANEL_OWNER_ALLOWED_IPS") or "").split(",")
        if ip.strip()
    )
    enforce_owner_ip_allowlist = _bool_env("ADMIN_PANEL_ENFORCE_OWNER_IP_ALLOWLIST", default=False)
    admin_password_max_age_days = _int_env("ADMIN_PANEL_ADMIN_PASSWORD_MAX_AGE_DAYS", 30, minimum=1)
    state_db_dsn = (
        os.getenv("ADMIN_PANEL_STATE_DSN")
        or "postgres://admin_panel:admin_panel@admin-panel-db:5432/admin_panel?sslmode=disable"
    ).strip()
    user_internal_api_token = (os.getenv("USER_INTERNAL_API_TOKEN") or "").strip() or None
    keys_section_enabled = _bool_env("ADMIN_PANEL_SHOW_KEYS", default=False)
    loki_base_url = _url_env("LOKI_BASE_URL", default="http://loki:3100")
    loki_services_raw = os.getenv(
        "LOKI_LOG_SERVICES",
        "user-service,email-service,email-sender,project-service,chat-service,notification-service,moderation-service,user-service-db,project-service-db,notification-service-db,moderation-service-db,kafka,kafka-sync,kafka-chat,kafka-moderation,admin-panel",
    )
    loki_services = tuple(
        svc.strip() for svc in loki_services_raw.split(",") if svc.strip()
    )
    loki_query_limit = _int_env("LOKI_QUERY_LIMIT", 300, minimum=1)
    loki_query_window_minutes = _int_env("LOKI_QUERY_WINDOW_MINUTES", 180, minimum=1)
    notification_service_base = _env(
        "NOTIFICATION_SERVICE_BASE",
        "NOTIFICATION_SERVICE_URL",
        default="http://notification-service:8088",
    ).strip() or "http://notification-service:8088"
    notification_admin_token = (os.getenv("NOTIFICATION_ADMIN_TOKEN") or "").strip() or None
    moderation_service_base = _env(
        "MODERATION_SERVICE_BASE",
        "MODERATION_SERVICE_BASE_URL",
        default="http://moderation-service:8087",
    ).strip() or "http://moderation-service:8087"
    moderation_admin_api_key = (
        os.getenv("MODERATION_ADMIN_API_KEY")
        or os.getenv("ADMIN_API_KEY")
        or ""
    ).strip() or None
    moderation_eod_hour = _clamp_int(_int_env("MODERATION_EOD_HOUR", 11, minimum=0), 0, 23)
    moderation_eod_minute = _clamp_int(_int_env("MODERATION_EOD_MINUTE", 0, minimum=0), 0, 59)
    docs_search_redis_url = _env("ADMIN_PANEL_DOCS_SEARCH_REDIS_URL", "REDIS_URL", default="").strip() or None
    docs_search_max_doc_chars = _int_env("ADMIN_PANEL_DOCS_SEARCH_MAX_DOC_CHARS", 180000, minimum=20000)
    grafana_url = _url_env("GRAFANA_URL", default="/grafana/")
    grafana_embed_url = _url_env(
        "GRAFANA_EMBED_URL",
        default="/grafana/d/flexikanban-overview/flexikanban-overview?orgId=1&refresh=30s&kiosk",
    )
    grafana_explore_url = _url_env("GRAFANA_EXPLORE_URL", default="/grafana/explore")

    swagger_sources = (
        SwaggerSource(
            slug="user-service",
            label="user-service",
            ui_url=_public_url(_env("SWAGGER_USER", "SWAGGER_USER_SERVICE"), "/admin/swagger/user-service/embed"),
            spec_url=_url_env("SWAGGER_USER_SPEC", default="http://user-service:8080/v3/api-docs"),
        ),
        SwaggerSource(
            slug="email-service",
            label="email-service",
            ui_url=_public_url(_env("SWAGGER_EMAIL_SERVICE"), "/admin/swagger/email-service/embed"),
            spec_url=_url_env("SWAGGER_EMAIL_SERVICE_SPEC", default="http://email-service:8081/v3/api-docs"),
        ),
        SwaggerSource(
            slug="project-service",
            label="project-service",
            ui_url=_public_url(_env("SWAGGER_PROJECT", "SWAGGER_PROJECT_SERVICE"), "/admin/swagger/project-service/embed"),
            spec_url=_url_env("SWAGGER_PROJECT_SPEC", default="http://project-service:8082/swagger/doc.json"),
        ),
        SwaggerSource(
            slug="chat-service",
            label="chat-service",
            ui_url=_public_url(_env("SWAGGER_CHAT", "SWAGGER_CHAT_SERVICE"), "/admin/swagger/chat-service/embed"),
            spec_url=_url_env("SWAGGER_CHAT_SPEC", default="http://chat-service:8086/swagger/doc.json"),
        ),
        SwaggerSource(
            slug="notification-service",
            label="notification-service",
            ui_url=_public_url(
                _env("SWAGGER_NOTIFICATION", "SWAGGER_NOTIFICATION_SERVICE"),
                "/admin/swagger/notification-service/embed",
            ),
            spec_url=_url_env(
                "SWAGGER_NOTIFICATION_SPEC",
                default="http://notification-service:8088/openapi.json",
            ),
        ),
    )

    log_targets = {
        "user-service": os.getenv(
            "LOG_CMD_USER",
            "docker compose logs --tail 200 user-service",
        ).split(),
        "email-service": os.getenv(
            "LOG_CMD_EMAIL_SERVICE",
            "docker compose logs --tail 200 email-service",
        ).split(),
        "email-sender": os.getenv(
            "LOG_CMD_EMAIL_SENDER",
            "docker compose logs --tail 200 email-sender",
        ).split(),
        "project-service": os.getenv(
            "LOG_CMD_PROJECT",
            "docker compose logs --tail 200 project-service",
        ).split(),
        "chat-service": os.getenv(
            "LOG_CMD_CHAT",
            "docker compose logs --tail 200 chat-service",
        ).split(),
        "user-service-db": os.getenv(
            "LOG_CMD_USER_DB",
            os.getenv("LOG_CMD_DB", "docker compose logs --tail 200 user-service-db"),
        ).split(),
        "project-service-db": os.getenv(
            "LOG_CMD_PROJECT_DB",
            os.getenv("LOG_CMD_DB", "docker compose logs --tail 200 project-service-db"),
        ).split(),
        "notification-service-db": os.getenv(
            "LOG_CMD_NOTIFICATION_DB",
            os.getenv("LOG_CMD_DB", "docker compose logs --tail 200 notification-service-db"),
        ).split(),
        "moderation-service-db": os.getenv(
            "LOG_CMD_MODERATION_DB",
            os.getenv("LOG_CMD_DB", "docker compose logs --tail 200 moderation-service-db"),
        ).split(),
        "kafka": os.getenv(
            "LOG_CMD_KAFKA",
            "docker compose logs --tail 200 kafka",
        ).split(),
        "kafka-sync": os.getenv(
            "LOG_CMD_KAFKA_SYNC",
            "docker compose logs --tail 200 kafka-sync",
        ).split(),
        "kafka-chat": os.getenv(
            "LOG_CMD_KAFKA_CHAT",
            "docker compose logs --tail 200 kafka-chat",
        ).split(),
        "kafka-moderation": os.getenv(
            "LOG_CMD_KAFKA_MODERATION",
            "docker compose logs --tail 200 kafka-moderation",
        ).split(),
        "moderation-service": os.getenv(
            "LOG_CMD_MODERATION",
            "docker compose logs --tail 200 moderation-service",
        ).split(),
        "notification-service": os.getenv(
            "LOG_CMD_NOTIFICATION",
            "docker compose logs --tail 200 notification-service",
        ).split(),
    }

    return AdminConfig(
        admin_password=admin_password,
        api_generator_base=api_generator_base,
        frontend_public_base=frontend_public_base,
        user_service_base=user_service_base,
        email_service_base=email_service_base,
        project_service_base=project_service_base,
        project_internal_token=project_internal_token,
        user_internal_admin_role_token=user_internal_admin_role_token,
        admin_request_signing_secret=admin_request_signing_secret,
        api_keys_token=api_keys_token,
        api_keys_view_token=api_keys_view_token,
        keys_section_enabled=keys_section_enabled,
        secret_key=secret_key,
        owner_email=owner_email,
        owner_allowed_ips=owner_allowed_ips,
        enforce_owner_ip_allowlist=enforce_owner_ip_allowlist,
        admin_password_max_age_days=admin_password_max_age_days,
        state_db_dsn=state_db_dsn,
        user_internal_api_token=user_internal_api_token,
        log_targets=log_targets,
        loki_base_url=loki_base_url,
        loki_services=loki_services,
        loki_query_limit=loki_query_limit,
        loki_query_window_minutes=loki_query_window_minutes,
        notification_service_base=notification_service_base,
        notification_admin_token=notification_admin_token,
        moderation_service_base=moderation_service_base,
        moderation_admin_api_key=moderation_admin_api_key,
        moderation_eod_hour=moderation_eod_hour,
        moderation_eod_minute=moderation_eod_minute,
        docs_search_redis_url=docs_search_redis_url,
        docs_search_max_doc_chars=docs_search_max_doc_chars,
        grafana_url=grafana_url,
        grafana_embed_url=grafana_embed_url,
        grafana_explore_url=grafana_explore_url,
        swagger_sources=swagger_sources,
        adminer_base_url=adminer_base_url,
        adminer_public_url=adminer_public_url,
        adminer_access_token=adminer_access_token,
        adminer_connections=adminer_connections,
    )


def _slugify(value: str) -> str:
    base = SLUG_RE.sub("-", value.lower()).strip("-")
    return base or "db"


def _load_adminer_connections() -> tuple[AdminerConnection, ...]:
    raw = os.getenv("ADMINER_CONNECTIONS_JSON", "").strip()
    if not raw:
        return tuple()

    try:
        data = json.loads(raw)
    except json.JSONDecodeError as exc:
        raise RuntimeError("ADMINER_CONNECTIONS_JSON должен быть валидным JSON") from exc

    if not isinstance(data, list):
        raise RuntimeError("ADMINER_CONNECTIONS_JSON должен содержать массив подключений")

    seen: set[str] = set()
    connections: list[AdminerConnection] = []
    for item in data:
        if not isinstance(item, dict):
            continue
        name = str(item.get("name", "")).strip() or "Database"
        driver = str(item.get("driver", "pgsql")).strip() or "pgsql"
        server = str(item.get("server", "")).strip() or "user-service-db"
        database = str(item.get("database", "")).strip() or "postgres"
        username = str(item.get("username", "")).strip() or "postgres"
        password = str(item.get("password", "")).strip()
        raw_url = str(item.get("url", "")).strip()
        conn_url = raw_url or None

        slug_base = _slugify(name)
        slug = slug_base
        index = 2
        while slug in seen:
            slug = f"{slug_base}-{index}"
            index += 1
        seen.add(slug)

        connections.append(
            AdminerConnection(
                slug=slug,
                name=name,
                driver=driver,
                server=server,
                database=database,
                username=username,
                password=password,
                url=conn_url,
            )
        )

    return tuple(connections)


__all__ = ["AdminConfig", "AdminerConnection", "load_config"]
