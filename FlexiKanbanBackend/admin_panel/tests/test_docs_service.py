"""Tests for Docs Hub asset rewriting and asset path resolution."""

from __future__ import annotations

import importlib.util
import sys
import tempfile
import types
import unittest
from pathlib import Path

TESTS_DIR = Path(__file__).resolve().parent
ADMIN_PANEL_ROOT = TESTS_DIR.parent
SERVICES_DIR = ADMIN_PANEL_ROOT / "services"


def _load_module(name: str, file_path: Path):
    spec = importlib.util.spec_from_file_location(name, file_path)
    assert spec and spec.loader
    module = importlib.util.module_from_spec(spec)
    sys.modules[name] = module
    spec.loader.exec_module(module)
    return module


admin_panel_pkg = types.ModuleType("admin_panel")
admin_panel_pkg.__path__ = [str(ADMIN_PANEL_ROOT)]
sys.modules.setdefault("admin_panel", admin_panel_pkg)

services_pkg = types.ModuleType("admin_panel.services")
services_pkg.__path__ = [str(SERVICES_DIR)]
sys.modules.setdefault("admin_panel.services", services_pkg)

_load_module("admin_panel.services.docs_markdown", SERVICES_DIR / "docs_markdown.py")
try:
    DOCS_SERVICE = _load_module("admin_panel.services.docs_service", SERVICES_DIR / "docs_service.py")
    DOCS_SERVICE_IMPORT_ERROR = None
except ModuleNotFoundError as exc:
    DOCS_SERVICE = None
    DOCS_SERVICE_IMPORT_ERROR = exc


@unittest.skipIf(DOCS_SERVICE is None, f"docs_service dependencies are unavailable: {DOCS_SERVICE_IMPORT_ERROR}")
class DocsServiceAssetRenderingTestCase(unittest.TestCase):
    def setUp(self) -> None:
        self._tmp_dir = tempfile.TemporaryDirectory()
        self.base_path = Path(self._tmp_dir.name)
        self._original_base_path = DOCS_SERVICE.BASE_PATH
        self._original_render_cache = DOCS_SERVICE._render_cache
        DOCS_SERVICE.BASE_PATH = self.base_path
        DOCS_SERVICE._render_cache = {}

    def tearDown(self) -> None:
        DOCS_SERVICE.BASE_PATH = self._original_base_path
        DOCS_SERVICE._render_cache = self._original_render_cache
        self._tmp_dir.cleanup()

    def test_render_document_rewrites_markdown_image_to_internal_asset_route(self) -> None:
        (self.base_path / "docs" / "diagrams").mkdir(parents=True)
        (self.base_path / "docs" / "diagrams" / "schema.svg").write_text("<svg></svg>", encoding="utf-8")
        (self.base_path / "docs" / "guide.md").write_text(
            "# Guide\n\n![Schema](./diagrams/schema.svg)\n",
            encoding="utf-8",
        )

        rendered = DOCS_SERVICE.render_document("docs/guide.md")

        self.assertIn('/admin/api/docs/asset?path=docs%2Fdiagrams%2Fschema.svg', rendered)
        self.assertNotIn('src="./diagrams/schema.svg"', rendered)

    def test_render_document_rewrites_raw_html_image_source(self) -> None:
        (self.base_path / "docs" / "images").mkdir(parents=True)
        (self.base_path / "docs" / "images" / "diagram.svg").write_text("<svg></svg>", encoding="utf-8")
        (self.base_path / "docs" / "guide.md").write_text(
            '# Guide\n\n<img src="./images/diagram.svg" alt="diagram" />\n',
            encoding="utf-8",
        )

        rendered = DOCS_SERVICE.render_document("docs/guide.md")

        self.assertIn('/admin/api/docs/asset?path=docs%2Fimages%2Fdiagram.svg', rendered)
        self.assertNotIn('src="./images/diagram.svg"', rendered)

    def test_render_document_rewrites_local_asset_link(self) -> None:
        (self.base_path / "docs" / "images").mkdir(parents=True)
        (self.base_path / "docs" / "images" / "diagram.svg").write_text("<svg></svg>", encoding="utf-8")
        (self.base_path / "docs" / "guide.md").write_text(
            "# Guide\n\n[Open diagram](./images/diagram.svg)\n",
            encoding="utf-8",
        )

        rendered = DOCS_SERVICE.render_document("docs/guide.md")

        self.assertIn('href="/admin/api/docs/asset?path=docs%2Fimages%2Fdiagram.svg"', rendered)

    def test_render_document_rewrites_diagram_directory_to_admin_route(self) -> None:
        (self.base_path / "docs" / "diagrams" / "c4" / "flexikanban").mkdir(parents=True)
        (self.base_path / "docs" / "guide.md").write_text(
            "# Guide\n\n[Diagrams](diagrams/c4/flexikanban)\n",
            encoding="utf-8",
        )

        rendered = DOCS_SERVICE.render_document("docs/guide.md")

        self.assertIn('href="/admin/diagrams/c4/flexikanban"', rendered)

    def test_render_document_rewrites_puml_link_to_diagram_anchor(self) -> None:
        diagrams_dir = self.base_path / "docs" / "diagrams" / "c4" / "flexikanban"
        diagrams_dir.mkdir(parents=True)
        (diagrams_dir / "example.puml").write_text("@startuml\nA -> B\n@enduml\n", encoding="utf-8")
        (self.base_path / "docs" / "guide.md").write_text(
            "# Guide\n\n[Example](diagrams/c4/flexikanban/example.puml)\n",
            encoding="utf-8",
        )

        rendered = DOCS_SERVICE.render_document("docs/guide.md")

        self.assertIn('href="/admin/diagrams/c4/flexikanban#diagram-example-puml"', rendered)

    def test_list_diagram_assets_builds_puml_render_metadata(self) -> None:
        diagrams_dir = self.base_path / "docs" / "diagrams" / "c4" / "flexikanban"
        diagrams_dir.mkdir(parents=True)
        (diagrams_dir / "example.puml").write_text("@startuml\nA -> B\n@enduml\n", encoding="utf-8")

        payload = DOCS_SERVICE.list_diagram_assets("c4/flexikanban")

        self.assertIsNotNone(payload)
        self.assertEqual(payload["path"], "c4/flexikanban")
        self.assertEqual(len(payload["items"]), 1)
        item = payload["items"][0]
        self.assertEqual(item["kind"], "puml")
        self.assertEqual(item["anchor"], "diagram-example-puml")
        self.assertIn("@startuml", item["source"])
        self.assertTrue(item["render_url"].startswith("https://www.plantuml.com/plantuml/svg/"))
        self.assertEqual(item["asset_url"], "/admin/api/docs/asset?path=docs%2Fdiagrams%2Fc4%2Fflexikanban%2Fexample.puml")

    def test_resolve_asset_path_rejects_traversal_and_unknown_suffix(self) -> None:
        (self.base_path / "docs").mkdir(parents=True)
        (self.base_path / "docs" / "secret.txt").write_text("secret", encoding="utf-8")

        self.assertIsNone(DOCS_SERVICE.resolve_asset_path("../secret.txt"))
        self.assertIsNone(DOCS_SERVICE.resolve_asset_path("docs/secret.txt"))


if __name__ == "__main__":
    unittest.main(verbosity=2)
