"""Panel HTTP routes facade.

Current handlers live in legacy module and are exposed here to keep backward
compatibility while the codebase migrates to feature-local handlers.
"""

from .....web.views import bp

__all__ = ["bp"]
