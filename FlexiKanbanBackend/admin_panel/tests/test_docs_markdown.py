"""Tests for Docs Hub markdown normalization helpers."""

from __future__ import annotations

import importlib.util
from pathlib import Path
import sys
import unittest

MODULE_PATH = Path(__file__).resolve().parents[1] / "services" / "docs_markdown.py"
SPEC = importlib.util.spec_from_file_location("admin_panel_docs_markdown", MODULE_PATH)
assert SPEC and SPEC.loader
DOCS_MARKDOWN = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = DOCS_MARKDOWN
SPEC.loader.exec_module(DOCS_MARKDOWN)

normalize_markdown_for_docs_hub = DOCS_MARKDOWN.normalize_markdown_for_docs_hub


class DocsMarkdownNormalizationTestCase(unittest.TestCase):
    def test_inserts_blank_line_before_flat_list(self) -> None:
        source = "Навигация\n- один\n- два\n"
        normalized = normalize_markdown_for_docs_hub(source)

        self.assertEqual(normalized, "Навигация\n\n- один\n- два\n")

    def test_inserts_blank_line_after_flat_list_before_paragraph(self) -> None:
        source = "- один\n- два\nСледующий абзац\n"
        normalized = normalize_markdown_for_docs_hub(source)

        self.assertEqual(normalized, "- один\n- два\n\nСледующий абзац\n")

    def test_keeps_nested_list_without_extra_blank_lines(self) -> None:
        source = "- родитель\n  - вложенный\n- второй\n"
        normalized = normalize_markdown_for_docs_hub(source)

        self.assertEqual(normalized, source)

    def test_does_not_rewrite_fenced_code(self) -> None:
        source = "```md\nНавигация\n- один\n- два\n```\n"
        normalized = normalize_markdown_for_docs_hub(source)

        self.assertEqual(normalized, source)


if __name__ == "__main__":
    unittest.main(verbosity=2)
