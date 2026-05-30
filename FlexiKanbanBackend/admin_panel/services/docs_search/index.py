"""In-memory docs index optimized for repeated search queries."""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
from typing import Iterable

from ..docs_service import BASE_PATH, read_doc_text
from .normalization import normalize_text, split_terms


@dataclass(slots=True)
class IndexedDoc:
    title: str
    file: str
    section: str
    mtime: float
    text: str
    text_norm: str
    title_norm: str
    file_norm: str
    section_norm: str
    blob_norm: str
    title_terms: tuple[str, ...]
    file_terms: tuple[str, ...]
    section_terms: tuple[str, ...]


class DocsSearchIndex:
    """Caches normalized docs data and refreshes only on file changes."""

    def __init__(self, max_chars: int = 180_000) -> None:
        self._signature: tuple[tuple[str, float], ...] = ()
        self._docs: list[IndexedDoc] = []
        self._max_chars = max(20_000, int(max_chars))

    def _build_signature(self, docs_meta: Iterable[dict]) -> tuple[tuple[str, float], ...]:
        signature: list[tuple[str, float]] = []
        for item in docs_meta:
            file = str(item.get("file") or "").strip()
            mtime = float(item.get("mtime") or 0.0)
            if not file:
                continue
            signature.append((file, mtime))
        signature.sort()
        return tuple(signature)

    def ensure(self, docs_meta: list[dict]) -> None:
        signature = self._build_signature(docs_meta)
        if signature == self._signature:
            return

        indexed: list[IndexedDoc] = []
        for item in docs_meta:
            file = str(item.get("file") or "").strip()
            if not file:
                continue
            full_path = (BASE_PATH / file).resolve()
            try:
                relative = full_path.relative_to(BASE_PATH)
            except ValueError:
                continue
            if not full_path.exists() or not full_path.is_file() or full_path.suffix.lower() != ".md":
                continue

            text = self._read_text(full_path)
            if len(text) > self._max_chars:
                text = text[: self._max_chars]

            title = str(item.get("title") or Path(relative).stem)
            section = str(item.get("section") or "")
            title_norm = normalize_text(title)
            file_norm = normalize_text(file)
            section_norm = normalize_text(section)
            text_norm = normalize_text(text)
            blob_norm = " ".join(
                value for value in (title_norm, file_norm, section_norm, text_norm) if value
            )
            title_terms = tuple(split_terms(title_norm))
            file_terms = tuple(split_terms(file_norm))
            section_terms = tuple(split_terms(section_norm))

            indexed.append(
                IndexedDoc(
                    title=title,
                    file=file,
                    section=section,
                    mtime=float(item.get("mtime") or 0.0),
                    text=text,
                    text_norm=text_norm,
                    title_norm=title_norm,
                    file_norm=file_norm,
                    section_norm=section_norm,
                    blob_norm=blob_norm,
                    title_terms=title_terms,
                    file_terms=file_terms,
                    section_terms=section_terms,
                )
            )

        indexed.sort(key=lambda item: (item.section, item.file))
        self._docs = indexed
        self._signature = signature

    @property
    def docs(self) -> list[IndexedDoc]:
        return self._docs

    def _read_text(self, path: Path) -> str:
        return read_doc_text(path) or ""
