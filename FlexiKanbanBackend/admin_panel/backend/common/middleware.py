"""Middleware facade for backend/common layer."""

from ...middleware import EnsureAdminPrefixMiddleware

__all__ = ["EnsureAdminPrefixMiddleware"]
