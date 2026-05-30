"""Markdown normalization helpers for Docs Hub rendering."""

from __future__ import annotations

import re

LIST_MARKER_RE = re.compile(r"^\s*(?:[-*+]|\d+[.)])\s+")
FENCE_RE = re.compile(r"^\s*(```|~~~)")


def is_list_marker(line: str) -> bool:
    """Return True when the line starts a markdown list item."""

    return bool(LIST_MARKER_RE.match(line or ""))


def is_list_continuation(line: str) -> bool:
    """Return True for indented continuation lines that belong to the previous item."""

    if not (line or "").strip():
        return False

    expanded = line.expandtabs(4)
    indent = len(expanded) - len(expanded.lstrip(" "))
    return indent >= 2


def normalize_markdown_for_docs_hub(text: str) -> str:
    """Insert missing blank lines around simple markdown lists.

    Python-Markdown is strict about list boundaries. In project docs there are many
    patterns like:

        Навигация
        - пункт 1
        - пункт 2

    Without an empty line before the first item the parser keeps that block as a
    paragraph. This normalizer inserts minimal blank lines around flat list blocks
    while leaving fenced code untouched.
    """

    if not text:
        return text

    lines = text.splitlines()
    normalized: list[str] = []
    in_fence = False

    def last_non_empty() -> str:
        for item in reversed(normalized):
            if item.strip():
                return item
        return ""

    for line in lines:
        if FENCE_RE.match(line):
            normalized.append(line)
            in_fence = not in_fence
            continue

        stripped = line.strip()
        if in_fence:
            normalized.append(line)
            continue

        prev_non_empty = last_non_empty()
        prev_is_list = is_list_marker(prev_non_empty)
        current_is_list = is_list_marker(line)

        if current_is_list and prev_non_empty and not prev_is_list and normalized and normalized[-1].strip():
            normalized.append("")

        if (
            not current_is_list
            and stripped
            and prev_non_empty
            and prev_is_list
            and not is_list_continuation(line)
            and normalized
            and normalized[-1].strip()
        ):
            normalized.append("")

        normalized.append(line)

    trailing_newline = "\n" if text.endswith("\n") else ""
    return "\n".join(normalized) + trailing_newline


__all__ = ["normalize_markdown_for_docs_hub", "is_list_marker", "is_list_continuation"]
