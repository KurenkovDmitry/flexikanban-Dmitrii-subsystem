"""Blueprint with all admin panel views."""

from __future__ import annotations

import ipaddress
import re
import time
from pathlib import Path
from urllib.parse import parse_qsl, urlencode, urlparse, urlsplit, urlunsplit, urlunparse
from uuid import UUID, uuid4

from flask import (
    Blueprint,
    abort,
    current_app,
    jsonify,
    redirect,
    render_template,
    request,
    send_file,
    send_from_directory,
    session,
    url_for,
)
from werkzeug.exceptions import NotFound

from ..config import AdminConfig, AdminerConnection, SwaggerSource
from ..services import (
    key_service,
    log_service,
    loki_service,
    moderation_service,
    notification_service,
    priority_email_service,
    project_insights_service,
    security_store,
    swagger_service,
    user_access_service,
    user_admin_service,
    user_auth_service,
    user_sso_service,
)
from .auth import (
    SESSION_ACCESS_TOKEN_REF,
    SESSION_EMAIL,
    SESSION_FLAG,
    SESSION_PASSWORD_ROTATION_REQUIRED,
    SESSION_ROLE,
    admin_required,
    current_role,
    is_owner,
    logged_in,
    login_required,
    owner_required,
)
from ..services.docs_service import (
    asset_mimetype,
    list_diagram_assets,
    render_document,
    resolve_asset_path,
    scan_documents,
)
from ..services.docs_search import get_docs_search_service
from .admin_attestation import AdminAttestationError, build_admin_attestation_headers

bp = Blueprint(
    "admin",
    __name__,
    static_folder=str(Path(__file__).resolve().parents[1] / "static"),
    static_url_path="/admin/static"
)


def _config() -> AdminConfig:
    return current_app.config["ADMIN_CONFIG"]


def _session_access_token_ref() -> str:
    return str(session.get(SESSION_ACCESS_TOKEN_REF, "")).strip()


def _clear_server_side_session_token(cfg: AdminConfig) -> None:
    token_ref = _session_access_token_ref()
    if token_ref:
        security_store.delete_session_access_token(cfg.state_db_dsn, token_ref)
    session.pop(SESSION_ACCESS_TOKEN_REF, None)


def _request_bearer_token() -> str:
    authorization = str(request.headers.get("Authorization", "")).strip()
    if not authorization:
        return ""
    scheme, _, token = authorization.partition(" ")
    if scheme.strip().lower() != "bearer":
        return ""
    return token.strip()


def _current_panel_access_token(cfg: AdminConfig) -> str:
    access_token = _request_bearer_token()
    if access_token:
        return access_token

    token_ref = _session_access_token_ref()
    if not token_ref:
        return ""
    token = security_store.get_session_access_token(cfg.state_db_dsn, token_ref)
    return str(token or "").strip()


def _current_admin_request_headers(cfg: AdminConfig) -> dict[str, str]:
    return build_admin_attestation_headers(
        cfg.admin_request_signing_secret,
        str(session.get(SESSION_EMAIL, "")),
        current_role(),
    )


def _require_current_panel_access_token(cfg: AdminConfig) -> str:
    access_token = _current_panel_access_token(cfg)
    if access_token:
        return access_token
    raise priority_email_service.PriorityEmailServiceError(
        "Для прямой отправки писем нужен SSO access token администратора. Войдите через user-service или откройте админку с Bearer токеном.",
        status_code=401,
    )


def _resolve_panel_identity_from_profile(profile: dict, cfg: AdminConfig) -> tuple[str, str]:
    email = str(profile.get("email", "")).strip().lower()
    if not email:
        raise user_auth_service.UserAuthError("user-service не вернул email профиля", 502)

    roles = _normalize_roles(profile)
    panel_role = _resolve_panel_role(email, roles, cfg)
    if panel_role is None:
        raise user_auth_service.UserAuthError("Доступ разрешён только ролям admin/owner", 403)
    return email, panel_role


def _store_panel_session(cfg: AdminConfig, email: str, panel_role: str | None, access_token: str) -> bool:
    if not panel_role:
        raise user_auth_service.UserAuthError("Не удалось определить роль для панели", 403)

    if panel_role == "owner" and cfg.enforce_owner_ip_allowlist:
        client_ip = _request_ip()
        if not security_store.is_owner_ip_allowed(cfg.state_db_dsn, client_ip):
            raise user_auth_service.UserAuthError(
                "IP не входит в access-list владельца. Добавьте адрес через owner-access list или войдите с разрешённого IP.",
                403,
            )

    next_path = str(session.get("next", "")).strip()
    _clear_server_side_session_token(cfg)
    session.clear()
    if next_path:
        session["next"] = next_path

    session[SESSION_FLAG] = True
    session[SESSION_EMAIL] = email
    session[SESSION_ROLE] = panel_role
    if access_token:
        token_ref = str(uuid4())
        security_store.upsert_session_access_token(
            cfg.state_db_dsn,
            token_ref,
            email,
            access_token,
        )
        session[SESSION_ACCESS_TOKEN_REF] = token_ref

    password_rotation_required = False
    if panel_role == "admin":
        password_rotation_required = security_store.is_admin_password_rotation_required(
            cfg.state_db_dsn,
            email,
            cfg.admin_password_max_age_days,
        )
    session[SESSION_PASSWORD_ROTATION_REQUIRED] = password_rotation_required
    return password_rotation_required


def _login_with_access_token(cfg: AdminConfig, access_token: str) -> bool:
    profile = user_auth_service.fetch_profile(cfg.user_service_base, access_token)
    email, panel_role = _resolve_panel_identity_from_profile(profile, cfg)
    return _store_panel_session(cfg, email, panel_role, access_token)


SESSION_KEYS_UNLOCKED = "keys_unlocked"
SESSION_ADMINER_UNLOCKED = "adminer_unlocked"
DB_UI_PROXY_METHODS = ["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"]
EXTERNAL_DB_UI_UPSTREAMS: dict[str, dict[str, tuple[str, ...] | str]] = {
    "mongo-express": {
        "targets": ("http://mongo-express:8081",),
        "base_path": "/admin/db/external/mongo-express",
    },
    "cassandra-web": {
        "targets": (
            "http://cassandra-web:8083",
            "http://cassandra-web:8080",
            "http://cassandra-web:80",
            "http://cassandra-web:3000",
        ),
        "base_path": "",
    },
}


def _docs_search_service():
    cfg = _config()
    return get_docs_search_service(
        redis_url=cfg.docs_search_redis_url,
        max_doc_chars=cfg.docs_search_max_doc_chars,
    )


def _is_truthy(value: str | None) -> bool:
    return str(value or "").strip().lower() in {"1", "true", "yes", "on"}


def _resolve_embed_theme() -> str:
    """Normalize the requested UI theme for admin auth and fallback pages."""

    candidate = (request.args.get("theme") or "").strip().lower()
    if candidate == "legacy":
        return "legacy"
    return "light"


@bp.before_request
def _bootstrap_sso_session_from_bearer():
    if request.endpoint == "admin.static" or logged_in():
        return None

    access_token = _request_bearer_token()
    if not access_token:
        return None

    try:
        _login_with_access_token(_config(), access_token)
    except user_auth_service.UserAuthError:
        return None
    return None


def _format_user_access_scope(scope: str) -> str:
    labels = {
        "insights": "просмотр ограниченной сводки",
        "simulate": "временная симуляция аккаунта",
        "delete": "разрешение на destructive delete-действия",
    }
    return labels.get((scope or "").strip().lower(), "доступ к данным")


def _build_user_access_approve_message(record: dict, approve_url: str) -> tuple[str, str]:
    scope = _format_user_access_scope(str(record.get("access_scope", "")))
    requested_by = str(record.get("requested_by", "")).strip() or "администратор"
    expires_at = str(record.get("expires_at", "")).strip() or "скоро"
    reason = str(record.get("reason", "")).strip() or "не указана"

    subject = f"Подтвердите {scope} для администратора FlexiKanban"
    body = (
        f"Администратор {requested_by} запросил {scope}.\n\n"
        f"Причина: {reason}\n"
        f"Ссылка для подтверждения: {approve_url}\n"
        f"Срок действия запроса: до {expires_at}\n\n"
        "Если вы не ожидаете этот запрос, просто отклоните его."
    )
    return subject, body


def _deliver_user_access_request(cfg: AdminConfig, record: dict, approve_url: str, user_context: dict) -> dict:
    channel = str(record.get("delivery_channel", "")).strip().lower()
    subject, body = _build_user_access_approve_message(record, approve_url)
    scope = str(record.get("access_scope", "")).strip().lower()
    title = "Требуется подтверждение доступа администратора"
    message = f"Администратор запросил {_format_user_access_scope(scope)}. Нажмите, чтобы решить запрос."

    if channel == "notification":
        notice = notification_service.create_notice(
            cfg.notification_service_base,
            cfg.notification_admin_token,
            str(record.get("user_id", "")),
            "admin.user_access.request",
            title,
            message,
            payload={
                "request_id": record.get("id"),
                "access_scope": scope,
                "approve_url": approve_url,
                "requested_by": record.get("requested_by"),
                "reason": record.get("reason"),
                "expires_at": record.get("expires_at"),
            },
            admin_headers=_current_admin_request_headers(cfg),
        )
        return {
            "channel": channel,
            "status": "sent",
            "recipient": str(user_context.get("user_id", "")),
            "notice_id": notice.get("notice_id"),
        }

    recipient_email = str(user_context.get("email", "")).strip().lower()
    if not recipient_email:
        raise priority_email_service.PriorityEmailServiceError("У пользователя не найден email", status_code=400)
    delivery = priority_email_service.send_priority_email(
            cfg.email_service_base,
            recipient_email,
            subject,
            body,
            access_token=_require_current_panel_access_token(cfg),
        )
    return {
        "channel": channel,
        "status": "sent",
        "recipient": recipient_email,
        "message_id": delivery.get("message_id"),
        "topic": delivery.get("topic"),
    }


def _build_impersonation_launch_urls(cfg: AdminConfig, access_token: str) -> dict[str, str]:
    bearer = f"Bearer {access_token}"
    launch_urls: dict[str, str] = {}
    for source in cfg.swagger_sources:
        if source.slug not in {"user-service", "project-service", "chat-service"}:
            continue
        launch_urls[source.slug] = url_for("admin.swagger_embed", slug=source.slug, token=bearer, _external=True)
    return launch_urls


def _request_ip() -> str:
    forwarded = request.headers.get("X-Forwarded-For", "")
    if forwarded:
        first = forwarded.split(",")[0].strip()
        if first:
            return first
    return (request.remote_addr or "").strip()


def _prepare_proxy_headers() -> dict[str, str]:
    headers = swagger_service.prepare_forward_headers(request.headers.items())
    headers.pop("Host", None)
    headers.pop("host", None)
    headers.pop("Content-Length", None)
    headers.pop("content-length", None)
    return headers


def _frontend_dist_dir() -> Path | None:
    """Locate a bundled SPA build for backend-side fallback serving."""

    base_dir = Path(__file__).resolve().parents[1]
    candidates = (
        base_dir / "frontend_dist",
        base_dir / "frontend" / "dist",
    )
    for candidate in candidates:
        if candidate.is_dir() and (candidate / "index.html").is_file():
            return candidate
    return None


def _frontend_available() -> bool:
    """Determine whether the new SPA can be served from any source."""

    return _frontend_dist_dir() is not None


def _apply_frontend_cache_headers(response, *, is_asset: bool):
    """Align backend-served SPA caching with nginx frontend caching."""

    if is_asset:
        response.headers["Cache-Control"] = "public, max-age=31536000, immutable"
    else:
        response.headers["Cache-Control"] = "no-store, no-cache, must-revalidate"
    return response


def _serve_embedded_frontend(proxy_path: str):
    """Serve the SPA build directly from the backend image when available."""

    dist_dir = _frontend_dist_dir()
    if dist_dir is None:
        return None

    normalized_path = proxy_path.strip("/")
    if normalized_path:
        try:
            response = send_from_directory(str(dist_dir), normalized_path)
            return _apply_frontend_cache_headers(
                response,
                is_asset=normalized_path.startswith("assets/"),
            )
        except NotFound:
            if normalized_path.startswith("assets/") or "." in Path(normalized_path).name:
                abort(404)

    response = send_from_directory(str(dist_dir), "index.html")
    return _apply_frontend_cache_headers(response, is_asset=False)
def _normalize_roles(profile: dict) -> set[str]:
    roles = profile.get("roles")
    if not isinstance(roles, list):
        return set()
    normalized: set[str] = set()
    for item in roles:
        role = str(item).strip().lower()
        if role.startswith("role_"):
            role = role[5:]
        if role:
            normalized.add(role)
    return normalized


def _resolve_panel_role(email: str, roles: set[str], cfg: AdminConfig) -> str | None:
    normalized_email = email.strip().lower()
    owner_email = cfg.owner_email.strip().lower()

    if normalized_email == owner_email:
        return "owner"
    if "owner" in roles:
        return "owner"
    if "admin" in roles:
        return "admin"
    return None


def _valid_ip(value: str) -> bool:
    try:
        ipaddress.ip_address(value)
        return True
    except ValueError:
        return False


def _valid_uuid(value: str) -> bool:
    try:
        UUID(str(value).strip())
        return True
    except ValueError:
        return False


TEMPLATE_SLUG_RE = re.compile(r"[^a-z0-9_-]+")
EMAIL_ADDRESS_RE = re.compile(r"^[^@\s]+@[^@\s]+\.[^@\s]+$")
EMAIL_RECIPIENT_SPLIT_RE = re.compile(r"[\s,;]+")
MAINTENANCE_MAIL_DEFAULT_SUBJECT = "FlexiKanban временно недоступен"
MAINTENANCE_MAIL_DEFAULT_BODY = (
    "Здравствуйте!\n\n"
    "Сейчас FlexiKanban временно недоступен: мы проводим технические работы и уже восстанавливаем сервис.\n\n"
    "Приносим извинения за неудобства. Мы сообщим отдельно, как только работа будет полностью восстановлена.\n\n"
    "Команда FlexiKanban"
)


def _normalize_template_slug(value: str) -> str:
    slug = TEMPLATE_SLUG_RE.sub("-", (value or "").strip().lower()).strip("-")
    return slug


def _render_marketing_text(template: str, content: str, variables: dict[str, str]) -> str:
    result = template.replace("{{content}}", content)
    for key, raw_value in variables.items():
        placeholder = "{{" + key + "}}"
        result = result.replace(placeholder, str(raw_value))
    return result


@bp.route("/admin/login", methods=["GET", "POST"])
def login():
    """Авторизация админки через user-service роли + owner fallback."""

    error = None
    cfg = _config()
    ui_theme = _resolve_embed_theme()

    if logged_in():
        if session.get(SESSION_PASSWORD_ROTATION_REQUIRED, False):
            return redirect(url_for("admin.rotate_password"))
        return redirect(session.pop("next", url_for("admin.dashboard")))

    access_token = _request_bearer_token()
    if access_token:
        try:
            password_rotation_required = _login_with_access_token(cfg, access_token)
        except user_auth_service.UserAuthError as exc:
            error = str(exc)
        else:
            if password_rotation_required:
                return redirect(url_for("admin.rotate_password"))
            return redirect(session.pop("next", url_for("admin.dashboard")))

    if request.method == "POST":
        email = (request.form.get("email", "") or "").strip().lower()
        password = request.form.get("password", "")
        if not email or not password:
            error = "Укажите email и пароль"
            return render_template("login.html", error=error, owner_email=cfg.owner_email, ui_theme=ui_theme)

        panel_role: str | None = None
        access_token = ""

        if email == cfg.owner_email and password == cfg.admin_password:
            panel_role = "owner"
        else:
            try:
                access_token = user_auth_service.login(cfg.user_service_base, email, password)
                profile = user_auth_service.fetch_profile(cfg.user_service_base, access_token)
                email, panel_role = _resolve_panel_identity_from_profile(profile, cfg)
            except user_auth_service.UserAuthError as exc:
                error = str(exc)
                return render_template("login.html", error=error, owner_email=cfg.owner_email, ui_theme=ui_theme)

        try:
            password_rotation_required = _store_panel_session(cfg, email, panel_role, access_token)
        except user_auth_service.UserAuthError as exc:
            error = str(exc)
            return render_template("login.html", error=error, owner_email=cfg.owner_email, ui_theme=ui_theme)

        if password_rotation_required:
            return redirect(url_for("admin.rotate_password"))
        return redirect(session.pop("next", url_for("admin.dashboard")))
    return render_template("login.html", error=error, owner_email=cfg.owner_email, ui_theme=ui_theme)


@bp.route("/admin/logout")
@login_required
def logout():
    """Завершить пользовательскую сессию и вернуть на страницу логина."""

    cfg = _config()
    _clear_server_side_session_token(cfg)
    session.clear()
    return redirect(url_for("admin.login"))


@bp.route("/admin/password/rotate", methods=["GET", "POST"])
@login_required
def rotate_password():
    cfg = _config()
    if is_owner():
        return redirect(url_for("admin.dashboard"))

    error = None
    success = None
    ui_theme = _resolve_embed_theme()
    if request.method == "POST":
        new_password = (request.form.get("new_password") or "").strip()
        confirm_password = (request.form.get("confirm_password") or "").strip()

        if len(new_password) < 8:
            error = "Новый пароль должен быть не короче 8 символов"
        elif new_password != confirm_password:
            error = "Пароли не совпадают"
        else:
            token_ref = _session_access_token_ref()
            access_token = security_store.get_session_access_token(cfg.state_db_dsn, token_ref)
            if not access_token:
                _clear_server_side_session_token(cfg)
                error = "Сессия user-service истекла, войдите заново"
            else:
                try:
                    user_auth_service.rotate_password(cfg.user_service_base, access_token, new_password)
                    security_store.mark_admin_password_changed(
                        cfg.state_db_dsn,
                        str(session.get(SESSION_EMAIL, "")),
                    )
                    session[SESSION_PASSWORD_ROTATION_REQUIRED] = False
                    success = "Пароль обновлён"
                    return redirect(url_for("admin.dashboard"))
                except user_auth_service.UserAuthError as exc:
                    error = str(exc)

    return render_template("password_rotate.html", error=error, success=success, ui_theme=ui_theme)


@bp.route("/admin/")
@login_required
def dashboard():
    """Главная страница панели."""

    if _frontend_available():
        return redirect(url_for("admin.frontend_proxy_root"))
    return _render_dashboard_template()


def _render_dashboard_template():
    """Отрисовать legacy-dashboard до полной миграции на SPA."""

    cfg = _config()
    return render_template(
        "dashboard.html",
        swagger_sources=cfg.swagger_sources,
        services=list(cfg.log_targets.keys()),
        grafana_url=cfg.grafana_url,
        grafana_embed_url=cfg.grafana_embed_url,
        grafana_explore_url=cfg.grafana_explore_url,
        notification_grid_enabled=bool(cfg.notification_service_base),
        moderation_enabled=bool(cfg.moderation_service_base),
        moderation_admin_configured=bool(cfg.moderation_admin_api_key),
        moderation_eod_hour=cfg.moderation_eod_hour,
        moderation_eod_minute=cfg.moderation_eod_minute,
        auth_role=current_role(),
        owner_email=cfg.owner_email,
        owner_mode=is_owner(),
        keys_section_enabled=cfg.keys_section_enabled,
        adminer_available=bool(cfg.adminer_connections),
        adminer_requires_token=bool(cfg.adminer_access_token),
    )


def _build_app_config_payload() -> dict:
    """Вернуть boot-конфиг для SPA админки."""

    cfg = _config()
    return {
        "auth": {
            "role": current_role(),
            "ownerMode": is_owner(),
            "ownerEmail": cfg.owner_email,
        },
        "links": {
            "logout": url_for("admin.logout"),
            "docs": url_for("admin.docs_page"),
            "legacyDashboard": url_for("admin.dashboard_legacy"),
        },
        "features": {
            "keysEnabled": cfg.keys_section_enabled,
            "notificationGridEnabled": bool(cfg.notification_service_base),
            "moderationEnabled": bool(cfg.moderation_service_base),
            "moderationAdminConfigured": bool(cfg.moderation_admin_api_key),
            "adminerAvailable": bool(cfg.adminer_connections),
            "adminerRequiresToken": bool(cfg.adminer_access_token),
            "adminerAccessLevel": _current_adminer_access_level(cfg),
        },
        "monitoring": {
            "services": list(cfg.log_targets.keys()),
            "grafanaUrl": cfg.grafana_url,
            "grafanaEmbedUrl": cfg.grafana_embed_url,
            "grafanaExploreUrl": cfg.grafana_explore_url,
            "swaggerSources": [
                {
                    "slug": source.slug,
                    "label": source.label,
                    "uiUrl": url_for("admin.swagger_embed", slug=source.slug),
                    "specUrl": url_for("admin.swagger_spec", slug=source.slug),
                }
                for source in cfg.swagger_sources
                if source.ui_url or source.spec_url
            ],
        },
        "moderation": {
            "eodRecheckTime": _moderation_eod_time(cfg),
        },
        "frontend": {
            "publicBase": cfg.frontend_public_base,
        },
    }


@bp.route("/admin/legacy")
@login_required
def dashboard_legacy():
    """Legacy dashboard for fallback/debugging."""

    return _render_dashboard_template()


@bp.route("/admin/api/app-config")
@login_required
def api_app_config():
    """Return SPA bootstrap configuration."""

    return jsonify(_build_app_config_payload())


@bp.route("/admin/app")
@login_required
def frontend_proxy_redirect():
    """Normalize SPA public path with trailing slash."""

    return redirect(url_for("admin.frontend_proxy_root"))


@bp.route("/admin/app/", defaults={"proxy_path": ""}, methods=DB_UI_PROXY_METHODS)
@bp.route("/admin/app/<path:proxy_path>", methods=DB_UI_PROXY_METHODS)
@login_required
def frontend_proxy_root(proxy_path: str):
    """Serve SPA assets and client routes directly from the backend image."""

    embedded_response = _serve_embedded_frontend(proxy_path)
    if embedded_response is not None:
        return embedded_response
    abort(404)


@bp.route("/admin/api/security/owner-ips", methods=["GET"])
@owner_required
def api_owner_ips_list():
    cfg = _config()
    return jsonify({"ips": security_store.list_owner_ips(cfg.state_db_dsn)})


@bp.route("/admin/api/security/owner-ips", methods=["POST"])
@owner_required
def api_owner_ips_add():
    cfg = _config()
    payload = request.get_json(silent=True) or {}
    ip_value = str(payload.get("ip", "")).strip()
    if not ip_value or not _valid_ip(ip_value):
        return jsonify({"error": "Некорректный IP"}), 400
    try:
        security_store.add_owner_ip(cfg.state_db_dsn, ip_value)
    except ValueError as exc:
        return jsonify({"error": str(exc)}), 400
    return jsonify({"status": "ok", "ips": security_store.list_owner_ips(cfg.state_db_dsn)})


@bp.route("/admin/api/security/owner-ips/<path:ip_value>", methods=["DELETE"])
@owner_required
def api_owner_ips_delete(ip_value: str):
    cfg = _config()
    candidate = (ip_value or "").strip()
    if not candidate:
        return jsonify({"error": "IP обязателен"}), 400
    deleted = security_store.remove_owner_ip(cfg.state_db_dsn, candidate)
    return jsonify({"deleted": deleted, "ips": security_store.list_owner_ips(cfg.state_db_dsn)})


@bp.route("/admin/api/security/grant-admin", methods=["POST"])
@owner_required
def api_owner_grant_admin():
    cfg = _config()
    payload = request.get_json(silent=True) or {}
    email = str(payload.get("email", "")).strip().lower()
    if not email:
        return jsonify({"error": "email обязателен"}), 400

    try:
        result = user_admin_service.grant_admin_role(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            cfg.user_internal_admin_role_token,
            email,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_admin_service.UserAdminServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    return jsonify(result)


@bp.route("/admin/api/security/admins", methods=["GET"])
@owner_required
def api_owner_admins_list():
    cfg = _config()
    try:
        result = user_admin_service.list_admin_roles(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            cfg.user_internal_admin_role_token,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_admin_service.UserAdminServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    return jsonify(result)


@bp.route("/admin/api/security/admins/<path:email>", methods=["DELETE"])
@owner_required
def api_owner_admin_revoke(email: str):
    cfg = _config()
    candidate = str(email or "").strip().lower()
    if not candidate:
        return jsonify({"error": "email обязателен"}), 400

    try:
        result = user_admin_service.revoke_admin_role(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            cfg.user_internal_admin_role_token,
            candidate,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_admin_service.UserAdminServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    return jsonify(result)


@bp.route("/admin/api/security/sso", methods=["GET"])
@owner_required
def api_owner_sso_state():
    cfg = _config()
    try:
        metadata = user_sso_service.fetch_sso_metadata(cfg.user_service_base)
        clients_payload = user_sso_service.list_sso_clients(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_sso_service.UserSSOServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    issuer = str(metadata.get("issuer", "")).strip()
    audiences = metadata.get("audiences_supported")
    audience = ""
    if isinstance(audiences, list) and audiences:
        audience = str(audiences[0]).strip()

    payload = {
        "metadata": {
            "base_url": issuer,
            "issuer": issuer,
            "audience": audience,
            "openid_configuration": issuer + "/.well-known/openid-configuration" if issuer else "",
            "oauth_metadata": issuer + "/.well-known/oauth-authorization-server" if issuer else "",
            "jwks_url": str(metadata.get("jwks_uri", "")).strip(),
            "introspection_url": str(metadata.get("introspection_endpoint", "")).strip(),
            "token_endpoint": str(metadata.get("token_endpoint", "")).strip(),
            "introspection_auth_methods": metadata.get("introspection_endpoint_auth_methods_supported") or [],
        },
        "clients": clients_payload.get("clients") if isinstance(clients_payload.get("clients"), list) else [],
    }
    return jsonify(payload)


@bp.route("/admin/api/security/sso/clients", methods=["POST"])
@owner_required
def api_owner_sso_client_create():
    cfg = _config()
    payload = request.get_json(silent=True) or {}
    display_name = str(payload.get("displayName", "")).strip()
    description = str(payload.get("description", "")).strip()
    allow_introspection = bool(payload.get("allowIntrospection", True))
    if not display_name:
        return jsonify({"error": "displayName обязателен"}), 400

    try:
        result = user_sso_service.create_sso_client(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            display_name,
            description,
            allow_introspection,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_sso_service.UserSSOServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    return jsonify(result)


@bp.route("/admin/api/security/sso/clients/<path:client_id>", methods=["PUT"])
@owner_required
def api_owner_sso_client_update(client_id: str):
    cfg = _config()
    payload = request.get_json(silent=True) or {}
    candidate = str(client_id or "").strip()
    if not candidate:
        return jsonify({"error": "clientId обязателен"}), 400

    kwargs = {}
    if "active" in payload:
        kwargs["active"] = bool(payload.get("active"))
    if "displayName" in payload:
        kwargs["display_name"] = str(payload.get("displayName", "")).strip()
    if "description" in payload:
        kwargs["description"] = str(payload.get("description", "")).strip()
    if "allowIntrospection" in payload:
        kwargs["allow_introspection"] = bool(payload.get("allowIntrospection"))

    try:
        result = user_sso_service.update_sso_client(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            candidate,
            admin_headers=_current_admin_request_headers(cfg),
            **kwargs,
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_sso_service.UserSSOServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    return jsonify(result)


@bp.route("/admin/api/security/sso/clients/<path:client_id>/rotate-secret", methods=["POST"])
@owner_required
def api_owner_sso_client_rotate_secret(client_id: str):
    cfg = _config()
    candidate = str(client_id or "").strip()
    if not candidate:
        return jsonify({"error": "clientId обязателен"}), 400

    try:
        result = user_sso_service.rotate_sso_client_secret(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            candidate,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_sso_service.UserSSOServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    return jsonify(result)


@bp.route("/admin/api/security/sso/clients/<path:client_id>", methods=["DELETE"])
@owner_required
def api_owner_sso_client_delete(client_id: str):
    cfg = _config()
    candidate = str(client_id or "").strip()
    if not candidate:
        return jsonify({"error": "clientId обязателен"}), 400

    try:
        result = user_sso_service.delete_sso_client(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            candidate,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_sso_service.UserSSOServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    return jsonify(result)


@bp.route("/admin/api/security/db-access", methods=["GET"])
@owner_required
def api_owner_db_access_get():
    cfg = _config()
    return jsonify({"levels": security_store.get_db_access_policy(cfg.state_db_dsn)})


@bp.route("/admin/api/security/db-access/admin", methods=["PUT"])
@owner_required
def api_owner_db_access_admin_update():
    cfg = _config()
    payload = request.get_json(silent=True) or {}
    access_level = str(payload.get("accessLevel", "")).strip().lower()
    try:
        levels = security_store.set_admin_db_access_level(cfg.state_db_dsn, access_level)
    except ValueError as exc:
        return jsonify({"error": str(exc)}), 400
    return jsonify({"levels": levels})


@bp.route("/admin/api/user-access/request", methods=["POST"])
@admin_required
def api_user_access_request():
    cfg = _config()
    payload = request.get_json(silent=True) or {}
    user_id = str(payload.get("user_id", "")).strip()
    reason = str(payload.get("reason", "")).strip()
    delivery_channel = str(payload.get("delivery_channel", "email")).strip().lower()
    access_scope = str(payload.get("access_scope", "insights")).strip().lower()
    expires_hours = payload.get("expires_hours", 24)
    if not _valid_uuid(user_id):
        return jsonify({"error": "Некорректный user_id"}), 400

    try:
        user_context = user_access_service.fetch_user_context(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            user_id,
            admin_headers=_current_admin_request_headers(cfg),
        )
        record = security_store.create_user_access_request(
            cfg.state_db_dsn,
            user_id=user_id,
            requested_by=str(session.get(SESSION_EMAIL, "")),
            reason=reason,
            delivery_channel=delivery_channel,
            access_scope=access_scope,
            expires_hours=int(expires_hours),
        )
    except ValueError as exc:
        return jsonify({"error": str(exc)}), 400
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_access_service.UserAccessServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    approve_url = url_for("admin.user_access_consent", token=record["token"], _external=True)
    try:
        delivery = _deliver_user_access_request(cfg, record, approve_url, user_context)
        record = security_store.mark_user_access_delivery(cfg.state_db_dsn, str(record.get("id", "")), "sent") or record
    except AdminAttestationError as exc:
        record = (
            security_store.mark_user_access_delivery(cfg.state_db_dsn, str(record.get("id", "")), "failed", str(exc))
            or record
        )
        return jsonify({"error": str(exc), "request": record, "approve_url": approve_url}), exc.status_code
    except notification_service.NotificationServiceError as exc:
        record = (
            security_store.mark_user_access_delivery(cfg.state_db_dsn, str(record.get("id", "")), "failed", str(exc))
            or record
        )
        return jsonify({"error": str(exc), "request": record, "approve_url": approve_url}), exc.status_code
    except priority_email_service.PriorityEmailServiceError as exc:
        record = (
            security_store.mark_user_access_delivery(cfg.state_db_dsn, str(record.get("id", "")), "failed", str(exc))
            or record
        )
        return jsonify({"error": str(exc), "request": record, "approve_url": approve_url}), exc.status_code

    return jsonify({
        "request": record,
        "approve_url": approve_url,
        "delivery": delivery,
        "message": "Запрос создан и отправлен пользователю на подтверждение",
    })


@bp.route("/admin/api/user-access/<user_id>/requests", methods=["GET"])
@admin_required
def api_user_access_requests(user_id: str):
    cfg = _config()
    if not _valid_uuid(user_id):
        return jsonify({"error": "Некорректный user_id"}), 400
    return jsonify({
        "user_id": user_id,
        "requests": security_store.list_user_access_requests(cfg.state_db_dsn, user_id),
    })


@bp.route("/admin/api/user-access/<user_id>/insights", methods=["GET"])
@admin_required
def api_user_access_insights(user_id: str):
    cfg = _config()
    if not _valid_uuid(user_id):
        return jsonify({"error": "Некорректный user_id"}), 400
    if not security_store.has_active_user_access(
        cfg.state_db_dsn,
        user_id,
        access_scopes=("insights", "simulate"),
    ):
        return jsonify({"error": "Нет подтверждённого согласия пользователя"}), 403

    internal_token = cfg.project_internal_token
    if not internal_token:
        return jsonify({"error": "PROJECT_AUTH_INTERNAL_TOKEN не настроен"}), 503

    try:
        projects = project_insights_service.list_user_projects(
            cfg.project_service_base,
            user_id,
            internal_token=internal_token,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except project_insights_service.ProjectInsightsError as exc:
        return jsonify({"error": str(exc)}), 502

    return jsonify({
        "user_id": user_id,
        "projects_total": len(projects),
        "projects": projects,
        "note": "Структура досок/колонок/тасков скрыта. Возвращена только сводка по проектам.",
    })


@bp.route("/admin/api/user-access/<user_id>/simulate", methods=["POST"])
@admin_required
def api_user_access_simulate(user_id: str):
    cfg = _config()
    if not _valid_uuid(user_id):
        return jsonify({"error": "Некорректный user_id"}), 400

    simulate_request = security_store.find_active_user_access(
        cfg.state_db_dsn,
        user_id,
        access_scopes=("simulate",),
    )
    if simulate_request is None:
        return jsonify({"error": "Нет активного подтверждения на симуляцию аккаунта"}), 403

    delete_request = security_store.find_active_user_access(
        cfg.state_db_dsn,
        user_id,
        access_scopes=("delete",),
    )

    try:
        session_payload = user_access_service.issue_impersonation_access(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            user_id,
            requested_by=str(session.get(SESSION_EMAIL, "")),
            expires_at=str(simulate_request.get("expires_at", "")),
            delete_access_expires_at=(
                str(delete_request.get("expires_at", "")).strip() if delete_request is not None else None
            ),
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_access_service.UserAccessServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    access_token = str(session_payload.get("accessToken", "")).strip()
    return jsonify({
        "user_id": user_id,
        "acting_as": session_payload.get("actingAs"),
        "access_token": access_token,
        "expires_at": session_payload.get("expiresAt"),
        "delete_access": bool(session_payload.get("deleteAccess")),
        "delete_access_expires_at": session_payload.get("deleteAccessExpiresAt"),
        "launch_urls": _build_impersonation_launch_urls(cfg, access_token) if access_token else {},
        "note": "Токен можно использовать для вызовов API и Swagger от имени пользователя.",
    })


def _moderation_eod_time(cfg: AdminConfig) -> str:
    return f"{cfg.moderation_eod_hour:02d}:{cfg.moderation_eod_minute:02d}"


def _parse_states_limit(raw_value: str | None) -> int:
    candidate = str(raw_value or "").strip()
    if not candidate:
        return 200
    try:
        value = int(candidate)
    except ValueError:
        return 200
    if value < 1:
        return 1
    if value > 500:
        return 500
    return value


@bp.route("/admin/api/moderation/terms", methods=["GET"])
@admin_required
def api_moderation_terms_list():
    cfg = _config()
    try:
        payload = moderation_service.list_terms(
            cfg.moderation_service_base,
            cfg.moderation_admin_api_key,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except moderation_service.ModerationServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    payload["eod_recheck_time"] = _moderation_eod_time(cfg)
    return jsonify(payload)


@bp.route("/admin/api/moderation/terms", methods=["POST"])
@admin_required
def api_moderation_terms_upsert():
    cfg = _config()
    payload = request.get_json(silent=True) or {}
    term = str(payload.get("term", "")).strip()
    severity = str(payload.get("severity", "")).strip().lower() or "hard"
    if not term:
        return jsonify({"error": "term обязателен"}), 400
    if severity not in {"hard", "soft"}:
        return jsonify({"error": "severity должен быть hard или soft"}), 400

    try:
        result = moderation_service.upsert_term(
            cfg.moderation_service_base,
            cfg.moderation_admin_api_key,
            term=term,
            severity=severity,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except moderation_service.ModerationServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    result["eod_recheck_time"] = _moderation_eod_time(cfg)
    return jsonify(result)


@bp.route("/admin/api/moderation/terms/<path:normalized>", methods=["DELETE"])
@admin_required
def api_moderation_terms_delete(normalized: str):
    cfg = _config()
    candidate = str(normalized or "").strip()
    if not candidate:
        return jsonify({"error": "normalized обязателен"}), 400

    try:
        result = moderation_service.delete_term(
            cfg.moderation_service_base,
            cfg.moderation_admin_api_key,
            normalized=candidate,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except moderation_service.ModerationServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    result["eod_recheck_time"] = _moderation_eod_time(cfg)
    return jsonify(result)


@bp.route("/admin/api/moderation/states", methods=["GET"])
@admin_required
def api_moderation_states_list():
    cfg = _config()
    limit = _parse_states_limit(request.args.get("limit"))
    only_blurred = _is_truthy(request.args.get("only_blurred", "true"))
    try:
        payload = moderation_service.list_states(
            cfg.moderation_service_base,
            cfg.moderation_admin_api_key,
            limit=limit,
            only_blurred=only_blurred,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except moderation_service.ModerationServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    payload["eod_recheck_time"] = _moderation_eod_time(cfg)
    return jsonify(payload)


@bp.route("/admin/api/moderation/images", methods=["GET"])
@admin_required
def api_moderation_images_list():
    cfg = _config()
    try:
        payload = moderation_service.list_images(
            cfg.moderation_service_base,
            cfg.moderation_admin_api_key,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except moderation_service.ModerationServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    payload["items"] = payload.get("images", [])
    payload["eod_recheck_time"] = _moderation_eod_time(cfg)
    return jsonify(payload)


@bp.route("/admin/api/moderation/images", methods=["POST"])
@admin_required
def api_moderation_images_upsert():
    cfg = _config()
    upload = request.files.get("file")

    try:
        if upload is not None:
            filename = str(upload.filename or "").strip() or "image"
            content_type = str(upload.mimetype or upload.content_type or "").strip() or "application/octet-stream"
            result = moderation_service.upsert_image_file(
                cfg.moderation_service_base,
                cfg.moderation_admin_api_key,
                filename=filename,
                content_type=content_type,
                data=upload.read(),
                admin_headers=_current_admin_request_headers(cfg),
            )
        else:
            payload = request.get_json(silent=True) or {}
            hash_value = str(payload.get("hash", "")).strip()
            if not hash_value:
                return jsonify({"error": "hash или image file обязателен"}), 400

            result = moderation_service.upsert_image(
                cfg.moderation_service_base,
                cfg.moderation_admin_api_key,
                hash_value=hash_value,
                admin_headers=_current_admin_request_headers(cfg),
            )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except moderation_service.ModerationServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    result["eod_recheck_time"] = _moderation_eod_time(cfg)
    return jsonify(result)


@bp.route("/admin/api/moderation/images/<path:hash_value>", methods=["DELETE"])
@admin_required
def api_moderation_images_delete(hash_value: str):
    cfg = _config()
    candidate = str(hash_value or "").strip()
    if not candidate:
        return jsonify({"error": "hash обязателен"}), 400

    try:
        result = moderation_service.delete_image(
            cfg.moderation_service_base,
            cfg.moderation_admin_api_key,
            hash_value=candidate,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except moderation_service.ModerationServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    result["eod_recheck_time"] = _moderation_eod_time(cfg)
    return jsonify(result)


def _parse_marketing_template_payload() -> tuple[str, str, str, str, dict | None] | tuple[None, None, None, None, None]:
    payload = request.get_json(silent=True) or {}
    slug = _normalize_template_slug(str(payload.get("slug", "")))
    name = str(payload.get("name", "")).strip()
    subject_template = str(payload.get("subject_template", "")).strip()
    body_template = str(payload.get("body_template", "")).strip()
    builder_schema = payload.get("builder_schema")
    if builder_schema is not None and not isinstance(builder_schema, dict):
        return None, None, None, None, None
    if not slug or not name or not subject_template or not body_template:
        return None, None, None, None, None
    return slug, name, subject_template, body_template, builder_schema


def _coerce_bool(value: object) -> bool:
    if isinstance(value, bool):
        return value
    return _is_truthy(str(value or ""))


def _parse_recipient_emails(value: object) -> tuple[list[str], list[str]]:
    if isinstance(value, list):
        raw_items = [str(item) for item in value]
    else:
        raw_items = EMAIL_RECIPIENT_SPLIT_RE.split(str(value or ""))

    emails: list[str] = []
    invalid: list[str] = []
    seen: set[str] = set()
    for item in raw_items:
        candidate = str(item).strip().lower()
        if not candidate:
            continue
        if not EMAIL_ADDRESS_RE.match(candidate):
            if candidate not in invalid:
                invalid.append(candidate)
            continue
        if candidate in seen:
            continue
        seen.add(candidate)
        emails.append(candidate)
    return emails, invalid


def _send_priority_email_batch(
    cfg: AdminConfig,
    access_token: str,
    recipients: list[str],
    subject: str,
    body: str,
) -> dict[str, object]:
    deliveries: list[dict[str, object]] = []
    failures: list[dict[str, object]] = []

    for recipient in recipients:
        try:
            delivery = priority_email_service.send_priority_email(
                cfg.email_service_base,
                recipient,
                subject,
                body,
                access_token=access_token,
            )
        except priority_email_service.PriorityEmailServiceError as exc:
            failures.append({
                "recipient": recipient,
                "error": str(exc),
                "status_code": exc.status_code,
            })
            continue

        deliveries.append({
            "recipient": recipient,
            "message_id": delivery.get("message_id"),
            "topic": delivery.get("topic"),
        })

    status = "sent"
    if failures and deliveries:
        status = "partial"
    elif failures:
        status = "failed"

    return {
        "status": status,
        "deliveries": deliveries,
        "failures": failures,
        "recipients_total": len(recipients),
        "sent_count": len(deliveries),
        "failed_count": len(failures),
    }


@bp.route("/admin/api/marketing/templates", methods=["GET"])
@admin_required
def api_marketing_templates_list():
    cfg = _config()
    templates = security_store.list_marketing_templates(cfg.state_db_dsn)
    return jsonify({"templates": templates, "total": len(templates)})


@bp.route("/admin/api/marketing/templates", methods=["POST"])
@admin_required
def api_marketing_templates_create():
    cfg = _config()
    slug, name, subject_template, body_template, builder_schema = _parse_marketing_template_payload()
    if slug is None:
        return jsonify({"error": "Некорректный payload шаблона"}), 400
    try:
        item = security_store.create_marketing_template(
            cfg.state_db_dsn,
            slug=slug,
            name=name,
            subject_template=subject_template,
            body_template=body_template,
            builder_schema=builder_schema,
            created_by=str(session.get(SESSION_EMAIL, "")),
        )
    except Exception as exc:
        return jsonify({"error": str(exc)}), 400
    return jsonify(item), 201


@bp.route("/admin/api/marketing/templates/<template_id>", methods=["PUT"])
@admin_required
def api_marketing_templates_update(template_id: str):
    cfg = _config()
    slug, name, subject_template, body_template, builder_schema = _parse_marketing_template_payload()
    if slug is None:
        return jsonify({"error": "Некорректный payload шаблона"}), 400
    try:
        item = security_store.update_marketing_template(
            cfg.state_db_dsn,
            template_id=template_id,
            slug=slug,
            name=name,
            subject_template=subject_template,
            body_template=body_template,
            builder_schema=builder_schema,
        )
    except Exception as exc:
        return jsonify({"error": str(exc)}), 400
    if item is None:
        return jsonify({"error": "Шаблон не найден"}), 404
    return jsonify(item)


@bp.route("/admin/api/marketing/templates/<template_id>", methods=["DELETE"])
@admin_required
def api_marketing_templates_delete(template_id: str):
    cfg = _config()
    deleted = security_store.delete_marketing_template(cfg.state_db_dsn, template_id)
    return jsonify({"deleted": deleted})


@bp.route("/admin/api/marketing/subscribers", methods=["GET"])
@admin_required
def api_marketing_subscribers():
    cfg = _config()
    try:
        emails = user_auth_service.list_marketing_subscribers(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_auth_service.UserAuthError as exc:
        return jsonify({"error": str(exc)}), 502
    return jsonify({"emails": emails, "total": len(emails)})


@bp.route("/admin/api/marketing/campaigns", methods=["GET"])
@admin_required
def api_marketing_campaigns():
    cfg = _config()
    items = security_store.list_marketing_campaigns(cfg.state_db_dsn, limit=30)
    return jsonify({"campaigns": items, "total": len(items)})


@bp.route("/admin/api/marketing/maintenance/send", methods=["POST"])
@admin_required
def api_marketing_maintenance_send():
    cfg = _config()
    payload = request.get_json(silent=True) or {}

    try:
        access_token = _require_current_panel_access_token(cfg)
    except priority_email_service.PriorityEmailServiceError as exc:
        return jsonify({"error": str(exc)}), exc.status_code

    subject = str(payload.get("subject", "")).strip() or MAINTENANCE_MAIL_DEFAULT_SUBJECT
    body_raw = payload.get("body")
    body = str(body_raw).strip() if body_raw is not None else ""
    body = body or MAINTENANCE_MAIL_DEFAULT_BODY

    manual_recipients, invalid_recipients = _parse_recipient_emails(
        payload.get("manual_recipients") if "manual_recipients" in payload else payload.get("recipients")
    )
    if invalid_recipients:
        return jsonify({
            "error": "Некорректные email получателей",
            "invalid_recipients": invalid_recipients,
        }), 400

    use_marketing_subscribers = _coerce_bool(payload.get("use_marketing_subscribers"))
    recipients = list(manual_recipients)
    recipient_set = set(recipients)
    warnings: list[str] = []

    if use_marketing_subscribers:
        try:
            subscriber_emails = user_auth_service.list_marketing_subscribers(
                cfg.user_service_base,
                cfg.user_internal_api_token,
                admin_headers=_current_admin_request_headers(cfg),
            )
        except AdminAttestationError as exc:
            if not recipients:
                return jsonify({"error": str(exc)}), exc.status_code
            warnings.append(str(exc))
        except user_auth_service.UserAuthError as exc:
            if not recipients:
                return jsonify({"error": str(exc)}), 502
            warnings.append(f"Не удалось загрузить подписчиков из user-service: {exc}")
        else:
            for email in subscriber_emails:
                if email in recipient_set:
                    continue
                recipient_set.add(email)
                recipients.append(email)

    if not recipients:
        return jsonify({
            "message": "Нет получателей для аварийной рассылки",
            "recipients_total": 0,
            "sent_count": 0,
            "failed_count": 0,
        })

    send_result = _send_priority_email_batch(
        cfg,
        access_token=access_token,
        recipients=recipients,
        subject=subject,
        body=body,
    )

    campaign = security_store.log_marketing_campaign(
        cfg.state_db_dsn,
        template_id=None,
        subject=subject,
        body=body,
        recipients_count=len(recipients),
        sent_count=int(send_result.get("sent_count") or 0),
        created_by=str(session.get(SESSION_EMAIL, "")),
        payload={
            "mode": "maintenance-direct",
            "manual_recipients": manual_recipients,
            "use_marketing_subscribers": use_marketing_subscribers,
            "warnings": warnings,
            "send_result": send_result,
        },
    )

    response_payload = {
        "campaign": campaign,
        "send_result": send_result,
        "recipients_total": len(recipients),
        "warnings": warnings,
    }
    return jsonify(response_payload)


@bp.route("/admin/api/marketing/send", methods=["POST"])
@admin_required
def api_marketing_send():
    cfg = _config()
    payload = request.get_json(silent=True) or {}
    template_id = str(payload.get("template_id", "")).strip() or None
    content = str(payload.get("content", "")).strip()

    variables_raw = payload.get("variables") or {}
    variables: dict[str, str] = {}
    if isinstance(variables_raw, dict):
        for key, value in variables_raw.items():
            key_text = str(key).strip()
            if not key_text:
                continue
            variables[key_text] = str(value)

    if template_id:
        template = security_store.get_marketing_template(cfg.state_db_dsn, template_id)
        if template is None:
            return jsonify({"error": "Шаблон не найден"}), 404
        subject = _render_marketing_text(str(template.get("subject_template") or ""), content, variables)
        body = _render_marketing_text(str(template.get("body_template") or ""), content, variables)
    else:
        subject = str(payload.get("subject", "")).strip()
        body = str(payload.get("body", "")).strip()
        if not subject or not body:
            return jsonify({"error": "Для кастомной рассылки нужны subject и body"}), 400
        subject = _render_marketing_text(subject, content, variables)
        body = _render_marketing_text(body, content, variables)

    try:
        emails = user_auth_service.list_marketing_subscribers(
            cfg.user_service_base,
            cfg.user_internal_api_token,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except user_auth_service.UserAuthError as exc:
        return jsonify({"error": str(exc)}), 502

    if not emails:
        return jsonify({"message": "Нет подписчиков для рассылки", "recipients_total": 0, "sent_count": 0})

    try:
        send_result = notification_service.send_marketing(
            cfg.notification_service_base,
            cfg.notification_admin_token,
            recipients=emails,
            subject=subject,
            body=body,
            key="marketing-broadcast",
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except notification_service.NotificationServiceError as exc:
        return jsonify({"error": str(exc)}), 502

    campaign = security_store.log_marketing_campaign(
        cfg.state_db_dsn,
        template_id=template_id,
        subject=subject,
        body=body,
        recipients_count=len(emails),
        sent_count=int(send_result.get("sent_count") or 0),
        created_by=str(session.get(SESSION_EMAIL, "")),
        payload={
            "template_id": template_id,
            "content": content,
            "variables": variables,
            "send_result": send_result,
        },
    )

    return jsonify({
        "campaign": campaign,
        "send_result": send_result,
        "recipients_total": len(emails),
    })


def _require_adminer_unlocked(cfg: AdminConfig) -> None:
    if is_owner() or not cfg.adminer_access_token:
        return
    if not session.get(SESSION_ADMINER_UNLOCKED):
        abort(403)


def _find_adminer_connection(cfg: AdminConfig, slug: str) -> AdminerConnection | None:
    for conn in cfg.adminer_connections:
        if conn.slug == slug:
            return conn
    return None


def _find_external_adminer_connection(cfg: AdminConfig, upstream_key: str) -> AdminerConnection | None:
    normalized = (upstream_key or "").strip().lower()
    if not normalized:
        return None
    for conn in cfg.adminer_connections:
        driver = (conn.driver or "").strip().lower()
        server = (conn.server or "").strip().lower()
        if driver == "external" and server == normalized:
            return conn
    return None


def _current_adminer_access_level(cfg: AdminConfig) -> str:
    if is_owner():
        return "write"
    if current_role() == "admin":
        return security_store.get_db_access_policy(cfg.state_db_dsn).get("admin", "write")
    return "none"


def _adminer_login_post_allowed() -> bool:
    if request.method != "POST":
        return False
    form_keys = {str(key) for key in request.form.keys()}
    return bool(form_keys) and all(key.startswith("auth[") for key in form_keys)


def _adminer_request_allowed_for_level(access_level: str) -> bool:
    if access_level == "write":
        return True
    if access_level == "none":
        return False
    return request.method in {"GET", "HEAD", "OPTIONS"} or _adminer_login_post_allowed()


def _resolve_public_url(value: str) -> str:
    """Преобразовать относительный путь в абсолютный URL текущего хоста."""

    value = value.strip()
    if value.startswith(("http://", "https://")):
        return value
    base = request.host_url.rstrip("/")
    suffix = value.lstrip("/")
    if not suffix:
        return base
    return f"{base}/{suffix}"


def _join_upstream_path(base_path: str, proxy_path: str) -> str:
    normalized_base = "/" + (base_path or "").strip("/")
    if normalized_base == "/":
        normalized_base = ""

    if proxy_path:
        normalized_proxy = "/" + proxy_path.lstrip("/")
    else:
        normalized_proxy = "/"

    if not normalized_base:
        return normalized_proxy
    return f"{normalized_base}{normalized_proxy}"


def _prepare_db_ui_proxy_headers() -> dict[str, str]:
    headers = swagger_service.prepare_forward_headers(request.headers.items())
    headers.pop("Host", None)
    headers.pop("host", None)
    headers.pop("Content-Length", None)
    headers.pop("content-length", None)
    return headers


def _rewrite_proxy_location(
    location_value: str,
    *,
    public_prefix: str,
    upstream_base_path: str,
    upstream_hosts: set[str],
) -> str:
    candidate = (location_value or "").strip()
    if not candidate:
        return candidate

    parsed = urlsplit(candidate)
    if parsed.scheme and parsed.netloc and parsed.netloc.lower() not in upstream_hosts:
        return candidate

    upstream_path = parsed.path or "/"
    normalized_base = "/" + (upstream_base_path or "").strip("/")
    if normalized_base == "/":
        normalized_base = ""

    normalized_path = upstream_path
    if normalized_base:
        if normalized_path == normalized_base:
            normalized_path = "/"
        elif normalized_path.startswith(normalized_base + "/"):
            normalized_path = normalized_path[len(normalized_base):]

    if not normalized_path.startswith("/"):
        normalized_path = "/" + normalized_path

    target_prefix = public_prefix.rstrip("/")
    rewritten_path = f"{target_prefix}{normalized_path}"
    return urlunsplit(("", "", rewritten_path, parsed.query, parsed.fragment))


def _proxy_db_ui_with_fallback(
    *,
    targets: tuple[str, ...],
    upstream_base_path: str,
    proxy_path: str,
    public_prefix: str,
) -> tuple[int, bytes, dict[str, str]]:
    if not targets:
        raise swagger_service.SwaggerSpecError("upstream targets не настроены")

    upstream_path = _join_upstream_path(upstream_base_path, proxy_path)
    request_headers = _prepare_db_ui_proxy_headers()
    request_params = request.args.to_dict(flat=False)
    request_body = request.get_data()
    errors: list[str] = []
    upstream_hosts = {
        urlsplit(target.rstrip("/")).netloc.lower()
        for target in targets
        if urlsplit(target.rstrip("/")).netloc
    }

    for target_base in targets:
        base = target_base.rstrip("/")
        target_url = f"{base}{upstream_path}"
        try:
            status_code, payload, response_headers = swagger_service.forward_request(
                request.method,
                target_url,
                params=request_params,
                data=request_body,
                headers=request_headers,
            )
        except swagger_service.SwaggerSpecError as exc:
            errors.append(str(exc))
            continue

        location_header = response_headers.get("Location") or response_headers.get("location")
        if location_header:
            rewritten_location = _rewrite_proxy_location(
                location_header,
                public_prefix=public_prefix,
                upstream_base_path=upstream_base_path,
                upstream_hosts=upstream_hosts,
            )
            if "Location" in response_headers:
                response_headers["Location"] = rewritten_location
            else:
                response_headers["location"] = rewritten_location

        return status_code, payload, response_headers

    detail = "; ".join(errors) if errors else "unknown upstream error"
    raise swagger_service.SwaggerSpecError(f"не удалось выполнить запрос к DB UI: {detail}")


def _build_adminer_url(cfg: AdminConfig, connection: AdminerConnection) -> str:
    """Сформировать URL Adminer с параметрами подключения."""

    if (connection.driver or "").strip().lower() == "external":
        upstream_key = (connection.server or "").strip().lower()
        if upstream_key:
            return url_for("admin.external_db_proxy_root", slug=upstream_key)
        return url_for("admin.external_db_proxy_root", slug=connection.slug)

    if connection.url:
        return _resolve_public_url(connection.url)

    base_url = _resolve_public_url(cfg.adminer_public_url)
    parsed = urlparse(base_url)
    query_items = parse_qsl(parsed.query, keep_blank_values=True)
    existing_keys = {key for key, _ in query_items}

    driver_key = (connection.driver or "").strip() or "pgsql"
    additions: list[tuple[str, str]] = []
    if driver_key and driver_key not in existing_keys and connection.server:
        additions.append((driver_key, connection.server))
    if "username" not in existing_keys and connection.username:
        additions.append(("username", connection.username))
    if "db" not in existing_keys and connection.database:
        additions.append(("db", connection.database))

    if not additions:
        return base_url

    query_items.extend(additions)
    new_query = urlencode(query_items, doseq=True)
    return urlunparse(parsed._replace(query=new_query))


def _find_swagger_source(cfg: AdminConfig, slug: str) -> SwaggerSource | None:
    for source in cfg.swagger_sources:
        if source.slug == slug:
            return source
    return None


@bp.route("/admin/api/adminer/connections")
@login_required
def api_adminer_connections():
    """Вернуть список доступных подключений Adminer (без паролей)."""

    cfg = _config()
    access_level = _current_adminer_access_level(cfg)
    if access_level == "none":
        return jsonify({"error": "Доступ к БД отключён владельцем панели."}), 403
    _require_adminer_unlocked(cfg)
    items = [
        {
            "slug": conn.slug,
            "name": conn.name,
            "driver": conn.driver,
            "server": conn.server,
            "database": conn.database,
            "username": conn.username,
            "url": _build_adminer_url(cfg, conn),
        }
        for conn in cfg.adminer_connections
    ]
    return jsonify({"accessLevel": access_level, "connections": items})


@bp.route("/admin/api/adminer/unlock", methods=["POST"])
@login_required
def api_adminer_unlock():
    """Разблокировать доступ к Adminer по токену."""

    cfg = _config()
    if not cfg.adminer_connections:
        return jsonify({"error": "Adminer не настроен"}), 404
    access_level = _current_adminer_access_level(cfg)
    if access_level == "none":
        return jsonify({"error": "Доступ к БД отключён владельцем панели."}), 403

    token = cfg.adminer_access_token
    if is_owner():
        session[SESSION_ADMINER_UNLOCKED] = True
        return jsonify({"status": "ok", "unlocked": True, "accessLevel": access_level})
    if not token:
        session[SESSION_ADMINER_UNLOCKED] = True
        return jsonify({"status": "ok", "unlocked": True, "accessLevel": access_level})

    payload = request.get_json(silent=True) or {}
    provided = str(payload.get("token", "")).strip()
    if not provided:
        return jsonify({"error": "Токен обязателен"}), 400
    if provided != token:
        return jsonify({"error": "Неверный токен"}), 403

    session[SESSION_ADMINER_UNLOCKED] = True
    return jsonify({"status": "ok", "unlocked": True, "accessLevel": access_level})


@bp.route("/admin/api/adminer/lock", methods=["POST"])
@login_required
def api_adminer_lock():
    """Заблокировать интерфейс Adminer."""

    session.pop(SESSION_ADMINER_UNLOCKED, None)
    return jsonify({"status": "ok"})


@bp.route("/admin/adminer/<slug>")
@login_required
def adminer_proxy(slug: str):
    """Перенаправить на страницу Adminer."""

    cfg = _config()
    access_level = _current_adminer_access_level(cfg)
    if access_level == "none":
        abort(403)
    _require_adminer_unlocked(cfg)
    connection = _find_adminer_connection(cfg, slug)
    if connection is None:
        abort(404)

    if (connection.driver or "").strip().lower() == "external":
        return redirect(_build_adminer_url(cfg, connection))

    target_url = url_for("admin.adminer_db_proxy_root")
    return render_template("adminer_login.html", target_url=target_url, connection=connection)


@bp.route("/admin/db/adminer/", defaults={"proxy_path": ""}, methods=DB_UI_PROXY_METHODS)
@bp.route("/admin/db/adminer/<path:proxy_path>", methods=DB_UI_PROXY_METHODS)
@login_required
def adminer_db_proxy_root(proxy_path: str):
    cfg = _config()
    access_level = _current_adminer_access_level(cfg)
    if access_level == "none" or not _adminer_request_allowed_for_level(access_level):
        abort(403)
    _require_adminer_unlocked(cfg)
    try:
        status_code, payload, response_headers = _proxy_db_ui_with_fallback(
            targets=("http://adminer:8080",),
            upstream_base_path="",
            proxy_path=proxy_path,
            public_prefix="/admin/db/adminer",
        )
    except swagger_service.SwaggerSpecError as exc:
        return jsonify({"error": str(exc)}), 502

    response = current_app.response_class(payload, status=status_code)
    for key, value in response_headers.items():
        response.headers[key] = value
    return response


@bp.route("/admin/db/external/<slug>/", defaults={"proxy_path": ""}, methods=DB_UI_PROXY_METHODS)
@bp.route("/admin/db/external/<slug>/<path:proxy_path>", methods=DB_UI_PROXY_METHODS)
@login_required
def external_db_proxy_root(slug: str, proxy_path: str):
    cfg = _config()
    access_level = _current_adminer_access_level(cfg)
    if access_level == "none" or not _adminer_request_allowed_for_level(access_level):
        abort(403)
    _require_adminer_unlocked(cfg)
    upstream_key = (slug or "").strip().lower()
    connection = _find_external_adminer_connection(cfg, upstream_key)
    if connection is None:
        abort(404)

    upstream = EXTERNAL_DB_UI_UPSTREAMS.get(upstream_key)
    if upstream is None:
        abort(404)

    targets = tuple(upstream.get("targets") or ())
    base_path = str(upstream.get("base_path") or "")
    try:
        status_code, payload, response_headers = _proxy_db_ui_with_fallback(
            targets=targets,
            upstream_base_path=base_path,
            proxy_path=proxy_path,
            public_prefix=f"/admin/db/external/{upstream_key}",
        )
    except swagger_service.SwaggerSpecError as exc:
        return jsonify({"error": str(exc)}), 502

    response = current_app.response_class(payload, status=status_code)
    for key, value in response_headers.items():
        response.headers[key] = value
    return response


@bp.route("/admin/swagger/<slug>/spec")
@login_required
def swagger_spec(slug: str):
    cfg = _config()
    source = _find_swagger_source(cfg, slug)
    if source is None or not source.spec_url:
        abort(404)
    try:
        payload, content_type = swagger_service.fetch_spec(
            source.spec_url,
            rewrite_base=url_for("admin.swagger_proxy", slug=slug, _external=True),
        )
    except swagger_service.SwaggerSpecError as exc:
        return jsonify({"error": str(exc)}), 502
    response = current_app.response_class(payload, mimetype=content_type)
    response.headers["Cache-Control"] = "no-store"
    return response


@bp.route("/admin/swagger/<slug>/embed")
@login_required
def swagger_embed(slug: str):
    cfg = _config()
    source = _find_swagger_source(cfg, slug)
    if source is None or not source.spec_url:
        abort(404)
    spec_url = url_for("admin.swagger_spec", slug=slug)
    return render_template(
        "swagger_embed.html",
        source=source,
        spec_url=spec_url,
        embed_theme=_resolve_embed_theme(),
    )


@bp.route("/admin/swagger/<slug>/proxy", defaults={"req_path": ""}, methods=["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"])
@bp.route("/admin/swagger/<slug>/proxy/<path:req_path>", methods=["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"])
@login_required
def swagger_proxy(slug: str, req_path: str):
    """Прозрачный прокси для Swagger Try it out (избегаем CORS)."""

    cfg = _config()
    source = _find_swagger_source(cfg, slug)
    if source is None or not source.spec_url:
        abort(404)

    target_base = swagger_service.resolve_base_url(source.spec_url)
    if not target_base:
        abort(400, "spec_url не содержит базовый адрес")

    target_url = swagger_service.build_target_url(target_base, req_path)
    files = {key: (file.filename, file.stream, file.mimetype) for key, file in request.files.items()}
    headers = swagger_service.prepare_forward_headers(request.headers.items())

    try:
        status, content, resp_headers = swagger_service.forward_request(
            request.method,
            target_url,
            params=request.args,
            data=request.get_data(),
            files=files or None,
            headers=headers,
        )
    except swagger_service.SwaggerSpecError as exc:
        return jsonify({"error": str(exc)}), 502

    response = current_app.response_class(content, status=status)
    for key, value in resp_headers.items():
        response.headers[key] = value
    return response


@bp.route("/admin/api/logs/<service>")
@login_required
def api_logs(service: str):
    """Вернуть последние логи указанного сервиса.

    :param service: str
        Имя сервиса из конфигурации.
    """

    cfg = _config()
    command = cfg.log_targets.get(service)
    use_loki = bool(cfg.loki_base_url) and service in cfg.loki_services

    if not command and not use_loki:
        return jsonify({"error": "unknown service"}), 404

    if use_loki:
        try:
            output = loki_service.fetch_logs(
                cfg.loki_base_url or "",
                service,
                limit=cfg.loki_query_limit,
                window_minutes=cfg.loki_query_window_minutes,
            )
            if command and output.strip().startswith("Нет логов в Loki"):
                fallback = log_service.fetch_logs(command, Path(current_app.config["PROJECT_ROOT"]))
                output = f"{output}\n\n[Docker fallback]\n{fallback}"
                return jsonify({"service": service, "source": "loki+docker-fallback", "output": output})
            return jsonify({"service": service, "source": "loki", "output": output})
        except loki_service.LokiQueryError as exc:
            if not command:
                return jsonify({"error": str(exc)}), 502
            fallback = log_service.fetch_logs(command, Path(current_app.config["PROJECT_ROOT"]))
            output = f"[Loki недоступен: {exc}]\n\n{fallback}"
            return jsonify({"service": service, "source": "docker-fallback", "output": output})

    output = log_service.fetch_logs(command, Path(current_app.config["PROJECT_ROOT"]))
    return jsonify({"service": service, "source": "docker", "output": output})


@bp.route("/admin/api/notification-grid", methods=["GET"])
@login_required
def api_notification_grid_list():
    cfg = _config()
    try:
        data = notification_service.list_grid(
            cfg.notification_service_base,
            cfg.notification_admin_token,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except notification_service.NotificationServiceError as exc:
        return jsonify({"error": str(exc)}), 502
    return jsonify(data)


def _parse_slot_payload() -> tuple[int, int, str] | tuple[None, None, None]:
    payload = request.get_json(silent=True) or {}
    try:
        hour = int(payload.get("hour"))
        minute = int(payload.get("minute"))
    except (TypeError, ValueError):
        return None, None, None
    label = str(payload.get("label", "")).strip()
    if not label or hour < 0 or hour > 23 or minute < 0 or minute > 59:
        return None, None, None
    return hour, minute, label


@bp.route("/admin/api/notification-grid", methods=["POST"])
@login_required
def api_notification_grid_create():
    hour, minute, label = _parse_slot_payload()
    if hour is None:
        return jsonify({"error": "Некорректный payload слота"}), 400
    cfg = _config()
    try:
        data = notification_service.create_slot(
            cfg.notification_service_base,
            cfg.notification_admin_token,
            {"hour": hour, "minute": minute, "label": label},
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except notification_service.NotificationServiceError as exc:
        return jsonify({"error": str(exc)}), 502
    return jsonify(data), 201


@bp.route("/admin/api/notification-grid/<slot_id>", methods=["PUT"])
@login_required
def api_notification_grid_update(slot_id: str):
    hour, minute, label = _parse_slot_payload()
    if hour is None:
        return jsonify({"error": "Некорректный payload слота"}), 400
    cfg = _config()
    try:
        data = notification_service.update_slot(
            cfg.notification_service_base,
            cfg.notification_admin_token,
            slot_id,
            {"hour": hour, "minute": minute, "label": label},
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except notification_service.NotificationServiceError as exc:
        return jsonify({"error": str(exc)}), 502
    return jsonify(data)


@bp.route("/admin/api/notification-grid/<slot_id>", methods=["DELETE"])
@login_required
def api_notification_grid_delete(slot_id: str):
    cfg = _config()
    try:
        data = notification_service.delete_slot(
            cfg.notification_service_base,
            cfg.notification_admin_token,
            slot_id,
            admin_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except notification_service.NotificationServiceError as exc:
        return jsonify({"error": str(exc)}), 502
    return jsonify(data)


@bp.route("/admin/api/keys", methods=["GET", "POST"])
@login_required
def api_keys():
    """Получить или сохранить ключи `api-generator` через внутренний API."""

    cfg = _config()
    if request.method == "GET":
        if not session.get(SESSION_KEYS_UNLOCKED):
            return jsonify({"locked": True})
        try:
            data = key_service.load_keys(
                cfg.api_generator_base,
                cfg.api_keys_token,
                extra_headers=_current_admin_request_headers(cfg),
            )
        except AdminAttestationError as exc:
            return jsonify({"error": str(exc)}), exc.status_code
        except key_service.KeyServiceError as exc:
            return jsonify({"error": str(exc)}), 502
        data["unlocked"] = True
        return jsonify(data)

    payload = request.get_json() or {}
    if not session.get(SESSION_KEYS_UNLOCKED):
        return jsonify({"error": "Просмотр и изменение ключей заблокированы"}), 403
    try:
        data = key_service.save_keys(
            cfg.api_generator_base,
            cfg.api_keys_token,
            payload,
            extra_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except key_service.KeyServiceError as exc:
        return jsonify({"error": str(exc)}), 400
    data["unlocked"] = True
    return jsonify(data)


@bp.route("/admin/api/keys/<provider>/<path:key_value>/enable", methods=["POST"])
@login_required
def api_keys_enable(provider: str, key_value: str):
    """Принудительно включить ключ."""

    cfg = _config()
    provider_name = provider.strip()
    key_value = key_value.strip()
    if not provider_name or not key_value:
        return jsonify({"error": "Некорректные параметры ключа"}), 400

    try:
        data = key_service.enable_key(
            cfg.api_generator_base,
            cfg.api_keys_token,
            provider_name,
            key_value,
            extra_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except key_service.KeyServiceError as exc:
        return jsonify({"error": str(exc)}), 400
    data["unlocked"] = True
    return jsonify(data)


@bp.route("/admin/api/keys/unlock", methods=["POST"])
@login_required
def api_keys_unlock():
    """Разблокировать отображение ключей по дополнительному токену."""

    cfg = _config()
    payload = request.get_json(silent=True) or {}
    provided = str(payload.get("token", ""))
    if not provided:
        return jsonify({"error": "Токен обязателен"}), 400
    if provided != cfg.api_keys_view_token:
        return jsonify({"error": "Неверный токен"}), 403
    session[SESSION_KEYS_UNLOCKED] = True
    return jsonify({"status": "ok"})


@bp.route("/admin/api/keys/lock", methods=["POST"])
@login_required
def api_keys_lock():
    """Заблокировать отображение ключей (по запросу администратора)."""

    session.pop(SESSION_KEYS_UNLOCKED, None)
    return jsonify({"status": "ok"})


@bp.route("/admin/api/keys/<provider>/<path:key_value>/disable", methods=["POST"])
@login_required
def api_keys_disable(provider: str, key_value: str):
    """Принудительно выключить ключ."""

    cfg = _config()
    provider_name = provider.strip()
    key_value = key_value.strip()
    if not provider_name or not key_value:
        return jsonify({"error": "Некорректные параметры ключа"}), 400

    try:
        data = key_service.disable_key(
            cfg.api_generator_base,
            cfg.api_keys_token,
            provider_name,
            key_value,
            extra_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except key_service.KeyServiceError as exc:
        return jsonify({"error": str(exc)}), 400
    data["unlocked"] = True
    return jsonify(data)


@bp.route("/admin/api/keys/<provider>/<path:key_value>/details", methods=["GET"])
@login_required
def api_keys_details(provider: str, key_value: str):
    """Получить метаданные по конкретному ключу."""

    if not session.get(SESSION_KEYS_UNLOCKED):
        return jsonify({"error": "Просмотр ключей заблокирован"}), 403

    cfg = _config()
    provider_name = provider.strip()
    key_value = key_value.strip()
    if not provider_name or not key_value:
        return jsonify({"error": "Некорректные параметры ключа"}), 400

    try:
        data = key_service.fetch_key_detail(
            cfg.api_generator_base,
            cfg.api_keys_token,
            provider_name,
            key_value,
            extra_headers=_current_admin_request_headers(cfg),
        )
    except AdminAttestationError as exc:
        return jsonify({"error": str(exc)}), exc.status_code
    except key_service.KeyServiceError as exc:
        return jsonify({"error": str(exc)}), 400
    data["unlocked"] = True
    return jsonify(data)


@bp.route("/admin/api/docs/list")
@login_required
def api_docs_list():
    docs = scan_documents()
    return jsonify({"docs": docs})


@bp.route("/admin/api/docs/view")
@login_required
def api_docs_view():
    file = request.args.get("file")
    if not file:
        return jsonify({"error": "file is required"}), 400
    html = render_document(file)
    return jsonify({"html": html})


@bp.route("/admin/api/docs/asset")
@login_required
def api_docs_asset():
    path = request.args.get("path")
    if not path:
        return jsonify({"error": "path is required"}), 400

    asset_path = resolve_asset_path(path)
    if asset_path is None:
        return jsonify({"error": "asset not found"}), 404

    response = send_file(asset_path, conditional=True, mimetype=asset_mimetype(asset_path))
    response.headers["X-Content-Type-Options"] = "nosniff"
    return response


@bp.route("/admin/api/docs/search")
@login_required
def api_docs_search():
    q = request.args.get("q", "")
    scope = (request.args.get("scope", "global") or "global").strip().lower()
    section = (request.args.get("section", "") or "").strip() or None
    match = (request.args.get("match", "all") or "all").strip().lower()
    strict = _is_truthy(request.args.get("strict", "0"))

    try:
        limit = int(request.args.get("limit", "20"))
    except ValueError:
        limit = 20
    try:
        offset = int(request.args.get("offset", "0"))
    except ValueError:
        offset = 0
    limit = max(1, min(limit, 50))
    offset = max(0, offset)

    service = _docs_search_service()
    previous_query = str(session.get("_docs_search_last_query") or "")
    payload = service.search(
        q,
        limit=limit,
        offset=offset,
        scope=scope,
        section=section,
        match=match,
        strict=strict,
        previous_query=previous_query,
    )

    track = _is_truthy(request.args.get("track", "0"))
    if track and q.strip():
        now = int(time.time())
        service.track_query(q, previous_query=previous_query)
        session["_docs_search_last_query"] = q
        session["_docs_search_last_query_ts"] = now

    return jsonify(payload)


@bp.route("/admin/api/docs/suggest")
@login_required
def api_docs_suggest():
    q = request.args.get("q", "")
    scope = (request.args.get("scope", "local") or "local").strip().lower()
    section = (request.args.get("section", "") or "").strip() or None
    match = (request.args.get("match", "names") or "names").strip().lower()
    strict = _is_truthy(request.args.get("strict", "0"))

    try:
        limit = int(request.args.get("limit", "8"))
    except ValueError:
        limit = 8
    limit = max(1, min(limit, 20))

    service = _docs_search_service()
    previous_query = str(session.get("_docs_search_last_query") or "")
    payload = service.suggest(
        q,
        scope=scope,
        section=section,
        match=match,
        strict=strict,
        limit=limit,
        previous_query=previous_query,
    )
    return jsonify(payload)


@bp.route("/admin/api/docs/feedback", methods=["POST"])
@login_required
def api_docs_feedback():
    payload = request.get_json(silent=True) or {}
    event = str(payload.get("event", "")).strip().lower()
    query = str(payload.get("query", "")).strip()
    file = str(payload.get("file", "")).strip()

    service = _docs_search_service()
    previous_query = str(session.get("_docs_search_last_query") or "")

    if event in {"search_submit", "global_search"}:
        if query:
            service.track_query(query, previous_query=previous_query)
            session["_docs_search_last_query"] = query
            session["_docs_search_last_query_ts"] = int(time.time())
        return jsonify({"status": "ok"})

    if event in {"open_doc", "suggest_click", "search_open"}:
        service.track_open(file, query=query)
        if query:
            service.track_query(query, previous_query=previous_query)
            session["_docs_search_last_query"] = query
            session["_docs_search_last_query_ts"] = int(time.time())
        return jsonify({"status": "ok"})

    return jsonify({"status": "ignored"})


@bp.route("/admin/docs")
@login_required
def docs_page():
    return render_template("docs_page.html", embed_theme=_resolve_embed_theme())


@bp.route("/admin/diagrams")
@login_required
def diagrams_index():
    return redirect(url_for("admin.diagrams_page", diagram_path="c4/flexikanban"))


@bp.route("/admin/diagrams/", defaults={"diagram_path": "c4/flexikanban"})
@bp.route("/admin/diagrams/<path:diagram_path>")
@login_required
def diagrams_page(diagram_path: str):
    diagrams = list_diagram_assets(diagram_path)
    if diagrams is None:
        abort(404)
    return render_template(
        "diagrams_page.html",
        diagrams=diagrams,
        embed_theme=_resolve_embed_theme(),
    )


@bp.route("/admin/user-access/consent/<token>", methods=["GET", "POST"])
def user_access_consent(token: str):
    cfg = _config()
    record = security_store.get_user_access_request_by_token(cfg.state_db_dsn, token)
    if record is None:
        return render_template(
            "user_access_consent.html",
            status="not_found",
            title="Запрос не найден",
            message="Ссылка недействительна или уже отозвана.",
            request_data=None,
        )

    status = str(record.get("status", "")).strip().lower()
    if request.method == "POST" and status == "pending":
        action = (request.form.get("action") or "").strip().lower()
        approved = action == "approve"
        updated = security_store.decide_user_access_request(cfg.state_db_dsn, token, approved)
        if updated is not None:
            record = updated
            status = str(record.get("status", "")).strip().lower()

    if status == "approved":
        title = "Доступ подтверждён"
        message = f"Админ получил {_format_user_access_scope(str(record.get('access_scope', '')))}."
    elif status == "rejected":
        title = "Доступ отклонён"
        message = "Запрос администратора отклонён."
    elif status == "expired":
        title = "Запрос истёк"
        message = "Срок действия запроса закончился. Попросите отправить новый."
    else:
        title = "Подтвердите доступ"
        message = (
            "Подтвердите, что вы разрешаете администратору получить только тот тип доступа, "
            "который указан ниже, и только на ограниченное время."
        )

    return render_template(
        "user_access_consent.html",
        status=status,
        title=title,
        message=message,
        request_data=record,
    )


@bp.route("/admin/health")
def health():
    return {"status": "ok"}


__all__ = ["bp"]
