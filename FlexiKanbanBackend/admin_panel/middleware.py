"""WSGI middleware helpers for the admin panel."""

from __future__ import annotations

from typing import Callable

WSGIApp = Callable[[dict, Callable], list]


class EnsureAdminPrefixMiddleware:
    """Inject the `/admin` prefix for proxied requests if nginx strips it.

    When nginx is configured with `proxy_pass .../` inside `location /admin/`,
    it removes the `/admin` segment before forwarding the request to Flask.
    This middleware ensures the application still sees the expected routes by
    prepending the prefix only when it is missing from ``PATH_INFO``.
    """

    def __init__(self, app: WSGIApp, prefix: str = "/admin") -> None:
        self.app = app
        # Normalise the prefix so we never end up with double slashes.
        prefix = prefix.strip()
        if not prefix:
            prefix = "/"
        if not prefix.startswith("/"):
            prefix = f"/{prefix}"
        self.prefix = prefix.rstrip("/") or "/"

    def __call__(self, environ: dict, start_response: Callable):  # type: ignore[override]
        prefix = self.prefix
        if prefix != "/":
            path = environ.get("PATH_INFO") or "/"
            if not path.startswith("/"):
                path = f"/{path}"
            if not path.startswith(prefix):
                # Preserve trailing slash for directory-style endpoints.
                suffix = path if path != "/" else "/"
                environ["PATH_INFO"] = f"{prefix}{suffix}"
        return self.app(environ, start_response)


__all__ = ["EnsureAdminPrefixMiddleware"]
