from __future__ import annotations

from pathlib import Path

from jinja2 import Environment, FileSystemLoader, StrictUndefined


class EmailTemplateRenderer:
    def __init__(self, templates_dir: str = "configs/email") -> None:
        templates_path = Path(templates_dir)
        self._env = Environment(
            loader=FileSystemLoader(str(templates_path)),
            autoescape=False,
            trim_blocks=True,
            lstrip_blocks=True,
            undefined=StrictUndefined,
        )

    def render(self, context: dict) -> tuple[str, str]:
        subject = self._env.get_template("subject.j2").render(**context).strip()
        body = self._env.get_template("body.j2").render(**context).strip()
        return subject, body
