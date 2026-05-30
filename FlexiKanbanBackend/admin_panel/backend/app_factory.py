"""Application factory composed from backend common and feature modules."""

from __future__ import annotations

import os
import time
from pathlib import Path

from flask import Flask
import psycopg

from .common.config import load_config
from .common.middleware import EnsureAdminPrefixMiddleware
from .features.panel.http.routes import bp as admin_blueprint
from .features.security.service import security_store


def _env_bool(name: str, default: bool = False) -> bool:
    raw = (os.getenv(name) or "").strip().lower()
    if not raw:
        return default
    return raw in {"1", "true", "yes", "on"}


def _sanitize_samesite(value: str) -> str:
    candidate = (value or "").strip().lower()
    if candidate in {"lax", "strict", "none"}:
        return candidate.capitalize()
    return "Strict"


def _initialize_state_store(dsn: str, owner_allowed_ips: tuple[str, ...]) -> None:
    """Initialize admin state storage with retry for transient Docker DNS/DB startup."""

    max_attempts = max(int(os.getenv("ADMIN_PANEL_STATE_DB_INIT_RETRIES", "20")), 1)
    delay_seconds = max(float(os.getenv("ADMIN_PANEL_STATE_DB_INIT_DELAY_SECONDS", "3")), 0.5)
    last_error: Exception | None = None

    for attempt in range(1, max_attempts + 1):
        try:
            security_store.initialize(dsn, owner_allowed_ips)
            return
        except psycopg.OperationalError as exc:
            last_error = exc
            if attempt >= max_attempts:
                break
            print(
                f"admin-panel state DB init failed (attempt {attempt}/{max_attempts}): {exc}. "
                f"Retrying in {delay_seconds:.1f}s...",
                flush=True,
            )
            time.sleep(delay_seconds)

    if last_error is not None:
        raise last_error


def create_app() -> Flask:
    """Build Flask app using feature-first backend package layout."""

    app = Flask(
        __name__,
        template_folder=str(Path(__file__).resolve().parents[1] / "templates"),
        static_folder=str(Path(__file__).resolve().parents[1] / "static"),
    )

    cfg = load_config()
    app.config["SECRET_KEY"] = cfg.secret_key
    app.config["ADMIN_CONFIG"] = cfg
    app.config["PROJECT_ROOT"] = Path(__file__).resolve().parents[2]
    app.config["SESSION_COOKIE_NAME"] = (os.getenv("ADMIN_PANEL_SESSION_COOKIE_NAME") or "fk_admin_session").strip()
    app.config["SESSION_COOKIE_HTTPONLY"] = True
    app.config["SESSION_COOKIE_PATH"] = "/admin"
    app.config["SESSION_COOKIE_SAMESITE"] = _sanitize_samesite(
        os.getenv("ADMIN_PANEL_SESSION_COOKIE_SAMESITE", "Strict")
    )
    app.config["SESSION_COOKIE_SECURE"] = _env_bool("ADMIN_PANEL_SESSION_COOKIE_SECURE", default=False)
    app.config["SESSION_REFRESH_EACH_REQUEST"] = False

    _initialize_state_store(cfg.state_db_dsn, cfg.owner_allowed_ips)

    app.register_blueprint(admin_blueprint)
    app.wsgi_app = EnsureAdminPrefixMiddleware(app.wsgi_app)
    return app


__all__ = ["create_app"]
