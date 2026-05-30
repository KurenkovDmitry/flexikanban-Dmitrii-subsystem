"""Docs feature service facades."""

from ....services import docs_service
from ....services.docs_search import get_docs_search_service

__all__ = ["docs_service", "get_docs_search_service"]
