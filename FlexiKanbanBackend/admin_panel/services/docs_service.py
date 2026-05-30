"""Docs Hub helpers for scanning, rendering and searching markdown files."""

from __future__ import annotations

import re
import zlib
from pathlib import Path
from typing import Dict, List
from urllib.parse import quote, unquote, urlsplit

import markdown
from markdown.extensions.codehilite import CodeHiliteExtension
from markdown.extensions.tables import TableExtension

from .docs_markdown import normalize_markdown_for_docs_hub

BASE_PATH = Path(__file__).resolve().parent.parent.parent

DOC_SOURCES = (
    BASE_PATH / "README.md",
    BASE_PATH / "admin_panel" / "USER_GUIDE.md",
    BASE_PATH / "docs",
)

MAX_SNIPPET_RADIUS = 60
DOC_READ_ENCODINGS = ("utf-8", "utf-8-sig", "cp1251", "cp866")
DOC_IMAGE_SUFFIXES = {
    ".svg",
    ".png",
    ".jpg",
    ".jpeg",
    ".gif",
    ".webp",
    ".bmp",
    ".avif",
}
DOC_DIAGRAM_SOURCE_SUFFIXES = {
    ".puml",
    ".plantuml",
    ".iuml",
}
DOC_ASSET_SUFFIXES = DOC_IMAGE_SUFFIXES | DOC_DIAGRAM_SOURCE_SUFFIXES
PLANTUML_SVG_BASE_URL = "https://www.plantuml.com/plantuml/svg"
_render_cache: dict[str, tuple[float, str]] = {}


def get_markdown_converter() -> markdown.Markdown:
    return markdown.Markdown(
        extensions=[
            "fenced_code",
            "sane_lists",
            "tables",
            "toc",
            CodeHiliteExtension(noclasses=False, pygments_style="dracula"),
            TableExtension(),
        ]
    )


def read_doc_text(path: Path) -> str | None:
    try:
        raw = path.read_bytes()
    except OSError:
        return None

    for encoding in DOC_READ_ENCODINGS:
        try:
            return raw.decode(encoding)
        except UnicodeDecodeError:
            continue

    return raw.decode("utf-8", errors="replace")


def _normalize_requested_path(file: str) -> str | None:
    raw = (file or "").strip().replace("\\", "/")
    if not raw:
        return None

    candidate = (BASE_PATH / raw).resolve()
    try:
        relative = candidate.relative_to(BASE_PATH)
    except ValueError:
        return None

    if candidate.suffix.lower() != ".md" or not candidate.exists() or not candidate.is_file():
        return None

    return relative.as_posix()


def resolve_asset_path(path: str) -> Path | None:
    raw = (path or "").strip().replace("\\", "/")
    if not raw:
        return None

    candidate = (BASE_PATH / raw).resolve()
    try:
        candidate.relative_to(BASE_PATH)
    except ValueError:
        return None

    if candidate.suffix.lower() not in DOC_ASSET_SUFFIXES or not candidate.exists() or not candidate.is_file():
        return None

    return candidate


def asset_mimetype(path: Path) -> str | None:
    if path.suffix.lower() in DOC_DIAGRAM_SOURCE_SUFFIXES:
        return "text/plain"
    return None


def _plantuml_encode_6bit(value: int) -> str:
    alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz-_"
    return alphabet[value & 0x3F]


def _plantuml_append_3bytes(b1: int, b2: int, b3: int) -> str:
    c1 = b1 >> 2
    c2 = ((b1 & 0x3) << 4) | (b2 >> 4)
    c3 = ((b2 & 0xF) << 2) | (b3 >> 6)
    c4 = b3 & 0x3F
    return "".join(
        (
            _plantuml_encode_6bit(c1),
            _plantuml_encode_6bit(c2),
            _plantuml_encode_6bit(c3),
            _plantuml_encode_6bit(c4),
        )
    )


def encode_plantuml_source(source: str) -> str:
    compressor = zlib.compressobj(level=9, wbits=-15)
    compressed = compressor.compress(source.encode("utf-8")) + compressor.flush()

    chunks: list[str] = []
    index = 0
    while index < len(compressed):
        remaining = len(compressed) - index
        b1 = compressed[index]
        b2 = compressed[index + 1] if remaining > 1 else 0
        b3 = compressed[index + 2] if remaining > 2 else 0
        encoded = _plantuml_append_3bytes(b1, b2, b3)
        if remaining == 1:
            chunks.append(encoded[:2])
        elif remaining == 2:
            chunks.append(encoded[:3])
        else:
            chunks.append(encoded)
        index += 3

    return "".join(chunks)


def plantuml_svg_url(source: str) -> str:
    return f"{PLANTUML_SVG_BASE_URL}/{encode_plantuml_source(source)}"


def diagram_anchor(relative_path: str) -> str:
    normalized = relative_path.strip().replace("\\", "/").lower()
    slug = re.sub(r"[^0-9a-zа-яё]+", "-", normalized, flags=re.IGNORECASE).strip("-")
    return f"diagram-{slug or 'item'}"


def _diagram_title(path: Path) -> str:
    name = path.stem
    if name.startswith("flexikanban-"):
        name = name[len("flexikanban-") :]
    return name.replace("-", " ").strip().title() or path.name


def _resolve_diagrams_root() -> Path:
    return (BASE_PATH / "docs" / "diagrams").resolve()


def _resolve_diagram_target(path: str) -> Path | None:
    raw = (path or "").strip().replace("\\", "/").lstrip("/")
    if raw.startswith("docs/diagrams/"):
        raw = raw[len("docs/diagrams/") :]

    diagrams_root = _resolve_diagrams_root()
    candidate = (diagrams_root / raw).resolve()
    try:
        candidate.relative_to(diagrams_root)
    except ValueError:
        return None

    if not candidate.exists():
        return None
    return candidate


def _build_diagram_public_path(relative_to_diagrams: str) -> str:
    cleaned = relative_to_diagrams.strip("/")
    if not cleaned:
        return "/admin/diagrams"
    return f"/admin/diagrams/{quote(cleaned, safe='/')}"


def _resolve_doc_diagram_link(current_file: str, href: str) -> str | None:
    parsed = urlsplit(href)
    if parsed.scheme or parsed.netloc:
        return None

    path_part = (parsed.path or "").strip()
    if not path_part:
        return None

    source_abs = (BASE_PATH / current_file).resolve()
    if path_part.startswith("/"):
        target_abs = (BASE_PATH / unquote(path_part.lstrip("/"))).resolve()
    else:
        target_abs = (source_abs.parent / unquote(path_part)).resolve()

    diagrams_root = _resolve_diagrams_root()
    try:
        relative = target_abs.relative_to(diagrams_root)
    except ValueError:
        return None

    if target_abs.is_dir():
        return _build_diagram_public_path(relative.as_posix())

    if not target_abs.is_file() or target_abs.suffix.lower() not in DOC_ASSET_SUFFIXES:
        return None

    parent_relative = target_abs.parent.relative_to(diagrams_root).as_posix()
    anchor = parsed.fragment or diagram_anchor(target_abs.relative_to(target_abs.parent).as_posix())
    return f"{_build_diagram_public_path(parent_relative)}#{quote(anchor, safe='')}"


def list_diagram_assets(path: str) -> dict | None:
    target = _resolve_diagram_target(path)
    if target is None:
        return None

    active_anchor = ""
    if target.is_file():
        active_anchor = diagram_anchor(target.relative_to(target.parent).as_posix())
        target = target.parent

    if not target.is_dir():
        return None

    diagrams_root = _resolve_diagrams_root()
    relative_dir = target.relative_to(diagrams_root).as_posix()
    files = [
        item
        for item in target.rglob("*")
        if item.is_file() and item.suffix.lower() in DOC_ASSET_SUFFIXES
    ]
    files.sort(key=lambda item: item.relative_to(target).as_posix().lower())

    items: list[dict] = []
    for file_path in files:
        relative_to_page = file_path.relative_to(target).as_posix()
        relative_to_base = file_path.relative_to(BASE_PATH).as_posix()
        suffix = file_path.suffix.lower()
        asset_url = _build_asset_url(relative_to_base)
        item = {
            "anchor": diagram_anchor(relative_to_page),
            "asset_url": asset_url,
            "folder": file_path.parent.relative_to(target).as_posix()
            if file_path.parent != target
            else "",
            "path": relative_to_base,
            "relative_path": relative_to_page,
            "title": _diagram_title(file_path),
        }

        if suffix in DOC_DIAGRAM_SOURCE_SUFFIXES:
            source = read_doc_text(file_path) or ""
            item.update(
                {
                    "kind": "puml",
                    "source": source,
                    "render_url": plantuml_svg_url(source) if source else "",
                }
            )
        else:
            item.update({"kind": "image", "source": "", "render_url": ""})
        items.append(item)

    return {
        "active_anchor": active_anchor,
        "items": items,
        "path": relative_dir,
        "public_path": _build_diagram_public_path(relative_dir),
        "title": relative_dir.replace("/", " / ") if relative_dir else "docs/diagrams",
    }


def _extract_title(path: Path) -> str:
    title = path.stem
    text = read_doc_text(path)
    if text is None:
        return title

    match = re.search(r"^#\s+(.+)", text, re.MULTILINE)
    if match:
        return match.group(1).strip()
    return title


def _build_section(relative_path: Path) -> str:
    parts = list(relative_path.parts)
    if not parts:
        return "root"

    if parts[0] == "docs":
        if len(parts) >= 3 and parts[1] == "services":
            return f"docs/services/{parts[2]}"
        if len(parts) >= 2:
            return f"docs/{parts[1]}"
        return "docs"

    return parts[0]


def _doc_info(path: Path) -> Dict:
    relative = path.relative_to(BASE_PATH)
    return {
        "title": _extract_title(path),
        "file": relative.as_posix(),
        "section": _build_section(relative),
        "mtime": path.stat().st_mtime,
    }


def scan_documents() -> List[Dict]:
    docs: list[Dict] = []
    seen: set[str] = set()

    for source in DOC_SOURCES:
        if source.is_file() and source.suffix.lower() == ".md":
            info = _doc_info(source)
            if info["file"] not in seen:
                docs.append(info)
                seen.add(info["file"])
            continue

        if source.is_dir():
            for file in source.rglob("*.md"):
                info = _doc_info(file)
                if info["file"] in seen:
                    continue
                docs.append(info)
                seen.add(info["file"])

    docs.sort(key=lambda item: (item["section"], item["file"]))
    return docs


def _resolve_doc_link(current_file: str, href: str) -> tuple[str, str] | None:
    parsed = urlsplit(href)
    if parsed.scheme or parsed.netloc:
        return None

    path_part = (parsed.path or "").strip()
    if not path_part or not path_part.lower().endswith(".md"):
        return None

    source_abs = (BASE_PATH / current_file).resolve()
    target_abs = (source_abs.parent / unquote(path_part)).resolve()

    try:
        relative = target_abs.relative_to(BASE_PATH)
    except ValueError:
        return None

    if target_abs.suffix.lower() != ".md" or not target_abs.exists() or not target_abs.is_file():
        return None

    anchor = (parsed.fragment or "").strip()
    return relative.as_posix(), anchor


def _resolve_doc_asset(current_file: str, raw_path: str) -> str | None:
    parsed = urlsplit(raw_path)
    if parsed.scheme or parsed.netloc:
        return None

    path_part = (parsed.path or "").strip()
    if not path_part:
        return None

    source_abs = (BASE_PATH / current_file).resolve()
    if path_part.startswith("/"):
        target_abs = (BASE_PATH / unquote(path_part.lstrip("/"))).resolve()
    else:
        target_abs = (source_abs.parent / unquote(path_part)).resolve()

    try:
        relative = target_abs.relative_to(BASE_PATH)
    except ValueError:
        return None

    if target_abs.suffix.lower() not in DOC_ASSET_SUFFIXES or not target_abs.exists() or not target_abs.is_file():
        return None

    return relative.as_posix()


def _build_asset_url(relative_path: str) -> str:
    return f'/admin/api/docs/asset?path={quote(relative_path, safe="")}'


def _rewrite_links(html: str, source_file: str) -> str:
    def repl(match: re.Match[str]) -> str:
        attr = match.group("attr").lower()
        quote_char = match.group("quote")
        raw_value = match.group("value")

        if attr == "href":
            resolved_doc = _resolve_doc_link(source_file, raw_value)
            if resolved_doc:
                rel_path, anchor = resolved_doc
                if anchor:
                    return f'href="#" data-doc="{rel_path}" data-anchor="{anchor}"'
                return f'href="#" data-doc="{rel_path}"'

            resolved_diagram = _resolve_doc_diagram_link(source_file, raw_value)
            if resolved_diagram:
                return f'{attr}={quote_char}{resolved_diagram}{quote_char}'

            resolved_asset = _resolve_doc_asset(source_file, raw_value)
            if resolved_asset:
                return f'{attr}={quote_char}{_build_asset_url(resolved_asset)}{quote_char}'

            return match.group(0)

        if attr == "src":
            resolved_asset = _resolve_doc_asset(source_file, raw_value)
            if resolved_asset:
                return f'{attr}={quote_char}{_build_asset_url(resolved_asset)}{quote_char}'

        return match.group(0)

    return re.sub(r'(?P<attr>href|src)=(?P<quote>["\'])(?P<value>.*?)(?P=quote)', repl, html, flags=re.IGNORECASE)


def render_document(file: str) -> str:
    normalized = _normalize_requested_path(file)
    if not normalized:
        return "<p><em>Документ не найден.</em></p>"

    full_path = BASE_PATH / normalized
    mtime = full_path.stat().st_mtime
    cached = _render_cache.get(normalized)
    if cached and cached[0] == mtime:
        return cached[1]

    text = read_doc_text(full_path)
    if text is None:
        return "<p><em>Не удалось прочитать документ.</em></p>"

    text = normalize_markdown_for_docs_hub(text)
    md = get_markdown_converter()
    rendered = md.convert(text)
    rendered = rendered.replace("¶", "")
    rendered = _rewrite_links(rendered, normalized)

    _render_cache[normalized] = (mtime, rendered)
    return rendered


def _extract_snippet(text: str, needle: str, radius: int = MAX_SNIPPET_RADIUS) -> str:
    idx = text.lower().find(needle)
    if idx < 0:
        return ""
    start = max(0, idx - radius)
    end = min(len(text), idx + len(needle) + radius)
    return text[start:end].replace("\n", " ").strip()


def search_docs(query: str) -> List[Dict]:
    needle = (query or "").strip().lower()
    if not needle:
        return []

    results: list[Dict] = []
    for info in scan_documents():
        path = BASE_PATH / info["file"]
        text = read_doc_text(path)
        if not text:
            continue

        if needle not in text.lower():
            continue

        results.append(
            {
                "title": info["title"],
                "file": info["file"],
                "section": info["section"],
                "snippet": _extract_snippet(text, needle),
            }
        )

    return results


__all__ = [
    "asset_mimetype",
    "diagram_anchor",
    "encode_plantuml_source",
    "list_diagram_assets",
    "plantuml_svg_url",
    "read_doc_text",
    "scan_documents",
    "render_document",
    "resolve_asset_path",
    "search_docs",
]
