"""Public package entrypoint for admin panel application factory."""

from .backend.app_factory import create_app

__all__ = ["create_app"]
