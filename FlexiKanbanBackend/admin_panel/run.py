"""Entry point for running the admin panel as a module."""

from __future__ import annotations

import os

try:  # when executed as module (python -m admin_panel.run)
    from . import create_app
except ImportError:  # fallback if launched as script
    from admin_panel import create_app


app = create_app()

if __name__ == "__main__":
    host = os.getenv("ADMIN_PANEL_HOST", "0.0.0.0")
    port = int(os.getenv("ADMIN_PANEL_PORT", "8090"))
    app.run(host=host, port=port)
