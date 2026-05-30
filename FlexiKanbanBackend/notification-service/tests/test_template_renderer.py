from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from jinja2.exceptions import UndefinedError

from src.template_renderer import EmailTemplateRenderer


class EmailTemplateRendererTestCase(unittest.TestCase):
    def test_render_returns_subject_and_body(self) -> None:
        with tempfile.TemporaryDirectory() as tmp_dir:
            templates_dir = Path(tmp_dir)
            (templates_dir / "subject.j2").write_text("Reminder for {{ user }}", encoding="utf-8")
            (templates_dir / "body.j2").write_text("You have {{ count }} pending tasks.", encoding="utf-8")

            renderer = EmailTemplateRenderer(templates_dir=str(templates_dir))
            subject, body = renderer.render({"user": "dima", "count": 3})

        self.assertEqual(subject, "Reminder for dima")
        self.assertEqual(body, "You have 3 pending tasks.")

    def test_render_fails_on_missing_context(self) -> None:
        with tempfile.TemporaryDirectory() as tmp_dir:
            templates_dir = Path(tmp_dir)
            (templates_dir / "subject.j2").write_text("Hello {{ user }}", encoding="utf-8")
            (templates_dir / "body.j2").write_text("Task count: {{ count }}", encoding="utf-8")

            renderer = EmailTemplateRenderer(templates_dir=str(templates_dir))
            with self.assertRaises(UndefinedError):
                renderer.render({"user": "dima"})


if __name__ == "__main__":
    unittest.main()
