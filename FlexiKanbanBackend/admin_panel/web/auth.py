"""Session based authentication helpers."""

from __future__ import annotations

from functools import wraps
from typing import Callable, TypeVar

from flask import redirect, request, session, url_for

T = TypeVar("T")


SESSION_FLAG = "logged"
SESSION_EMAIL = "auth_email"
SESSION_ROLE = "auth_role"
# Cookie session must not contain bearer tokens; we keep only server-side token reference.
SESSION_ACCESS_TOKEN_REF = "auth_access_token_ref"
SESSION_PASSWORD_ROTATION_REQUIRED = "password_rotation_required"


def logged_in() -> bool:
    """Проверить, авторизован ли пользователь в текущей сессии."""

    return session.get(SESSION_FLAG, False)


def current_role() -> str:
    return str(session.get(SESSION_ROLE, "")).strip().lower()


def is_owner() -> bool:
    return current_role() == "owner"


def is_admin() -> bool:
    return current_role() in {"owner", "admin"}


def password_rotation_required() -> bool:
    return bool(session.get(SESSION_PASSWORD_ROTATION_REQUIRED, False))


def login_required(view: Callable[..., T]) -> Callable[..., T]:
    """Декоратор для защиты view-функций требованием авторизации."""

    @wraps(view)
    def wrapper(*args, **kwargs):
        if not logged_in():
            session["next"] = request.path
            return redirect(url_for("admin.login"))
        rotate_path = url_for("admin.rotate_password")
        logout_path = url_for("admin.logout")
        if password_rotation_required() and request.path not in {rotate_path, logout_path}:
            return redirect(url_for("admin.rotate_password"))
        return view(*args, **kwargs)

    return wrapper


def admin_required(view: Callable[..., T]) -> Callable[..., T]:
    @wraps(view)
    def wrapper(*args, **kwargs):
        if not logged_in():
            session["next"] = request.path
            return redirect(url_for("admin.login"))
        if not is_admin():
            return redirect(url_for("admin.dashboard"))
        rotate_path = url_for("admin.rotate_password")
        logout_path = url_for("admin.logout")
        if password_rotation_required() and request.path not in {rotate_path, logout_path}:
            return redirect(url_for("admin.rotate_password"))
        return view(*args, **kwargs)

    return wrapper


def owner_required(view: Callable[..., T]) -> Callable[..., T]:
    @wraps(view)
    def wrapper(*args, **kwargs):
        if not logged_in():
            session["next"] = request.path
            return redirect(url_for("admin.login"))
        if not is_owner():
            return redirect(url_for("admin.dashboard"))
        return view(*args, **kwargs)

    return wrapper


__all__ = [
    "logged_in",
    "login_required",
    "admin_required",
    "owner_required",
    "is_admin",
    "is_owner",
    "current_role",
    "password_rotation_required",
    "SESSION_FLAG",
    "SESSION_EMAIL",
    "SESSION_ROLE",
    "SESSION_ACCESS_TOKEN_REF",
    "SESSION_PASSWORD_ROTATION_REQUIRED",
]
