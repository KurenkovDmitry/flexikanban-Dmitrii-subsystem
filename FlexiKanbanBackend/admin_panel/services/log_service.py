"""Log retrieval for docker-compose managed services."""

from __future__ import annotations

import shutil
import subprocess
from pathlib import Path
from typing import Iterable, List, Optional, Tuple


def _parse_tail_and_service(command: Iterable[str]) -> Tuple[Optional[int], Optional[str]]:
    """Extract tail length and service name from compose command list."""

    parts = list(command)
    if not parts:
        return None, None

    tail = None
    service = parts[-1]
    if "--tail" in parts:
        try:
            idx = parts.index("--tail")
            tail = int(parts[idx + 1])
        except (ValueError, IndexError):
            tail = None
    return tail, service


def _fetch_via_sdk(service: Optional[str], tail: Optional[int]) -> Optional[str]:
    """Try to collect logs using docker SDK (docker-py)."""

    if not service:
        return None

    try:
        import docker
        from docker.errors import DockerException
    except ModuleNotFoundError:
        return None

    client = docker.from_env()
    filters = {"label": f"com.docker.compose.service={service}"}
    try:
        containers = client.containers.list(all=True, filters=filters)
    except DockerException as exc:  # pragma: no cover - depends on docker runtime
        client.close()
        return f"Не удалось подключиться к Docker: {exc}"

    if not containers:
        client.close()
        return f"Контейнеры сервиса {service} не найдены"

    outputs: list[str] = []
    for container in containers:
        try:
            if tail is not None:
                raw = container.logs(tail=tail)
            else:
                raw = container.logs()
        except DockerException as exc:  # pragma: no cover - depends on docker runtime
            outputs.append(f"[{container.name}] ошибка чтения логов: {exc}")
            continue

        text = raw.decode("utf-8", errors="replace") if isinstance(raw, bytes) else str(raw)
        header = f"=== {container.name} ==="
        outputs.append(f"{header}\n{text.strip() or '(пусто)'}")

    client.close()
    return "\n\n".join(outputs)


def fetch_logs(command: List[str], project_root: Path) -> str:
    """Retrieve logs via docker CLI with docker SDK fallback."""

    if command and shutil.which(command[0]):
        result = subprocess.run(
            command,
            cwd=project_root,
            capture_output=True,
            text=True,
            check=False,
        )
        if result.returncode == 0:
            return result.stdout

        tail, service = _parse_tail_and_service(command)
        fallback = _fetch_via_sdk(service, tail)
        return fallback or (result.stderr or result.stdout or "Не удалось получить логи")

    tail, service = _parse_tail_and_service(command)
    fallback = _fetch_via_sdk(service, tail)
    if fallback:
        return fallback
    return "docker недоступен. Подключите docker.sock или запустите панель на хосте."


__all__ = ["fetch_logs"]
