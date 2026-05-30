#!/usr/bin/env python3
"""Ensure grpcio-tools is available before generating protobuf stubs."""

from __future__ import annotations

import importlib.util
import subprocess
import sys


def ensure_package(module_name: str, package_name: str) -> None:
    if importlib.util.find_spec(module_name) is None:
        subprocess.check_call(
            [
                sys.executable,
                "-m",
                "pip",
                "install",
                "--disable-pip-version-check",
                package_name,
            ]
        )


def main() -> int:
    ensure_package("grpc_tools", "grpcio-tools")
    return 0


if __name__ == "__main__":  # pragma: no cover - script entry point
    raise SystemExit(main())
