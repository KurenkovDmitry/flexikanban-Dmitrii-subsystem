"""Text normalization and keyboard layout helpers for docs search."""

from __future__ import annotations

import re

LAT_TO_CYR = str.maketrans(
    "`qwertyuiop[]asdfghjkl;'zxcvbnm,./",
    "ёйцукенгшщзхъфывапролджэячсмитьбю.",
)
CYR_TO_LAT = str.maketrans(
    "ёйцукенгшщзхъфывапролджэячсмитьбю.",
    "`qwertyuiop[]asdfghjkl;'zxcvbnm,./",
)

NON_WORD_RE = re.compile(r"[^a-z0-9а-яё]+", re.IGNORECASE)
SPACE_RE = re.compile(r"\s+")


def normalize_text(value: str) -> str:
    """Normalize text for cheap fuzzy matching."""

    text = (value or "").strip().lower().replace("ё", "е")
    text = NON_WORD_RE.sub(" ", text)
    return SPACE_RE.sub(" ", text).strip()


def swap_layout_to_cyr(value: str) -> str:
    """Try to convert text typed in EN layout into RU symbols."""

    return (value or "").lower().translate(LAT_TO_CYR)


def swap_layout_to_lat(value: str) -> str:
    """Try to convert text typed in RU layout into EN symbols."""

    return (value or "").lower().translate(CYR_TO_LAT)


def build_query_variants(query: str) -> list[str]:
    """Build unique query variants for typo/layout tolerant search."""

    raw = (query or "").strip()
    if not raw:
        return []

    candidates = [
        normalize_text(raw),
        normalize_text(swap_layout_to_cyr(raw)),
        normalize_text(swap_layout_to_lat(raw)),
    ]
    out: list[str] = []
    seen: set[str] = set()
    for item in candidates:
        if not item or item in seen:
            continue
        out.append(item)
        seen.add(item)
    return out


def split_terms(value: str) -> list[str]:
    """Split normalized text into unique terms preserving order."""

    normalized = normalize_text(value)
    if not normalized:
        return []
    out: list[str] = []
    seen: set[str] = set()
    for term in normalized.split(" "):
        if not term or term in seen:
            continue
        out.append(term)
        seen.add(term)
    return out

