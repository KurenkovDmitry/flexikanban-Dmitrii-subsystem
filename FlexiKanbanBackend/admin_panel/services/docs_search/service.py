"""High-level docs search service with custom ranking and suggestions."""

from __future__ import annotations

import math
import random
import re
import threading
from dataclasses import dataclass
from difflib import SequenceMatcher
from typing import Any

from ..docs_service import scan_documents
from .index import DocsSearchIndex, IndexedDoc
from .normalization import build_query_variants, normalize_text, split_terms
from .popularity import HybridPopularityStore

MAX_RESULT_LIMIT = 50
DEFAULT_RESULT_LIMIT = 20
DEFAULT_SUGGEST_LIMIT = 8

SNIPPET_RADIUS = 80
WHITESPACE_RE = re.compile(r"\s+")


@dataclass(slots=True)
class RankedDoc:
    doc: IndexedDoc
    score: float
    fuzzy_ratio: float
    matched_variant: str
    reasons: list[str]
    popular_score: float
    query_file_score: float


class DocsSearchService:
    """Search over markdown docs with typo/layout-aware suggestions."""

    def __init__(self, redis_url: str | None = None, max_doc_chars: int = 180_000) -> None:
        self._index = DocsSearchIndex(max_chars=max_doc_chars)
        self._popularity = HybridPopularityStore(redis_url)
        self._lock = threading.RLock()

    def refresh(self) -> None:
        docs_meta = scan_documents()
        with self._lock:
            self._index.ensure(docs_meta)

    def suggest(
        self,
        query: str,
        *,
        scope: str = "local",
        match: str = "names",
        strict: bool = False,
        limit: int = DEFAULT_SUGGEST_LIMIT,
        section: str | None = None,
        previous_query: str | None = None,
    ) -> dict[str, Any]:
        normalized = normalize_text(query)
        match_mode = self._normalize_match_mode(match, default="names")
        limit = max(1, min(limit, 20))
        self.refresh()

        if not normalized:
            return {
                "suggestions": [],
                "related_queries": self._related_queries("", limit=6),
                "scope": scope,
                "match": match_mode,
                "strict": bool(strict),
            }

        variants = build_query_variants(query)
        docs = self._filtered_docs(scope=scope, section=section)
        ranked = self._rank_docs(
            docs,
            query=normalized,
            variants=variants,
            previous_query=normalize_text(previous_query or ""),
            include_content=match_mode in {"all", "content"},
            match_mode=match_mode,
            strict=bool(strict),
        )
        top = self._blend_ranked(ranked, limit=limit, query=normalized)
        suggestions = [self._suggestion_payload(item) for item in top]
        return {
            "suggestions": suggestions,
            "related_queries": self._related_queries(normalized, limit=6),
            "scope": scope,
            "match": match_mode,
            "strict": bool(strict),
        }

    def search(
        self,
        query: str,
        *,
        limit: int = DEFAULT_RESULT_LIMIT,
        offset: int = 0,
        scope: str = "global",
        section: str | None = None,
        match: str = "all",
        strict: bool = False,
        previous_query: str | None = None,
    ) -> dict[str, Any]:
        normalized = normalize_text(query)
        match_mode = self._normalize_match_mode(match, default="all")
        limit = max(1, min(limit, MAX_RESULT_LIMIT))
        offset = max(0, int(offset))
        self.refresh()

        if not normalized:
            return {
                "results": [],
                "total": 0,
                "offset": offset,
                "limit": limit,
                "has_more": False,
                "related_queries": self._related_queries("", limit=6),
                "suggestions": [],
                "match": match_mode,
                "strict": bool(strict),
            }

        variants = build_query_variants(query)
        docs = self._filtered_docs(scope=scope, section=section)
        ranked = self._rank_docs(
            docs,
            query=normalized,
            variants=variants,
            previous_query=normalize_text(previous_query or ""),
            include_content=match_mode in {"all", "content"},
            match_mode=match_mode,
            strict=bool(strict),
        )

        total = len(ranked)
        page = ranked[offset : offset + limit]
        results = [self._search_payload(item, variants) for item in page]
        has_more = offset + limit < total

        return {
            "results": results,
            "total": total,
            "offset": offset,
            "limit": limit,
            "has_more": has_more,
            "related_queries": self._related_queries(normalized, limit=6),
            "suggestions": [
                self._suggestion_payload(item)
                for item in self._blend_ranked(ranked, limit=8, query=normalized)
            ],
            "match": match_mode,
            "strict": bool(strict),
        }

    def track_query(self, query: str, previous_query: str | None = None) -> None:
        normalized = normalize_text(query)
        prev = normalize_text(previous_query or "")
        if len(normalized) < 2:
            return
        self._popularity.bump_query(normalized)
        if prev:
            self._popularity.bump_query_transition(prev, normalized)

    def track_open(self, file: str, query: str | None = None) -> None:
        normalized_file = (file or "").strip()
        normalized_query = normalize_text(query or "")
        if not normalized_file:
            return
        self._popularity.bump_file(normalized_file)
        if normalized_query:
            self._popularity.bump_query_file(normalized_query, normalized_file)

    def _normalize_match_mode(self, value: str | None, *, default: str) -> str:
        mode = str(value or "").strip().lower()
        mapping = {
            "all": "all",
            "names": "names",
            "name": "names",
            "title": "names",
            "titles": "names",
            "paths": "paths",
            "path": "paths",
            "content": "content",
            "text": "content",
            "body": "content",
        }
        return mapping.get(mode, default)

    def _filtered_docs(self, *, scope: str, section: str | None) -> list[IndexedDoc]:
        docs = list(self._index.docs)
        section_normalized = normalize_text(section or "")
        if scope == "local" and section_normalized:
            docs = [doc for doc in docs if normalize_text(doc.section) == section_normalized]
        return docs

    def _doc_matches_mode(
        self,
        *,
        doc: IndexedDoc,
        variants: list[str],
        match_mode: str,
        include_content: bool,
        strict: bool,
    ) -> bool:
        if match_mode == "all":
            return True
        if not variants:
            return False

        names_threshold = 0.84 if strict else 0.76
        path_threshold = 0.88 if strict else 0.74
        fuzzy_names_threshold = 0.84 if strict else 0.54
        fuzzy_paths_threshold = 0.88 if strict else 0.54
        for variant in variants:
            if not variant:
                continue

            token_names_threshold = 0.85 if strict else (0.60 if self._compact_len(variant) <= 4 else 0.66)
            token_paths_threshold = 0.88 if strict else 0.62
            title_token_ratio = self._best_token_ratio(variant, doc.title_terms)
            file_token_ratio = self._best_token_ratio(variant, doc.file_terms)

            if match_mode == "names":
                if variant in doc.title_norm or variant in doc.file_norm:
                    return True
                if variant in doc.title_terms or variant in doc.file_terms:
                    return True
                if max(title_token_ratio, file_token_ratio) >= token_names_threshold:
                    return True
                if (
                    SequenceMatcher(None, variant, doc.title_norm).ratio() >= names_threshold
                    or SequenceMatcher(None, variant, doc.file_norm).ratio() >= names_threshold
                ):
                    return True
                if (
                    SequenceMatcher(None, variant, doc.title_norm).ratio() >= fuzzy_names_threshold
                    or SequenceMatcher(None, variant, doc.file_norm).ratio() >= fuzzy_names_threshold
                ):
                    return True
                continue

            if match_mode == "paths":
                if variant in doc.file_norm or doc.file_norm.startswith(variant):
                    return True
                if variant in doc.file_terms:
                    return True
                if file_token_ratio >= token_paths_threshold:
                    return True
                if SequenceMatcher(None, variant, doc.file_norm).ratio() >= path_threshold:
                    return True
                if SequenceMatcher(None, variant, doc.file_norm).ratio() >= fuzzy_paths_threshold:
                    return True
                continue

            if match_mode == "content" and include_content:
                if variant in doc.text_norm:
                    return True
                terms = split_terms(variant)
                if terms and all(term in doc.text_norm for term in terms):
                    return True
                if not strict and terms and any(term in doc.text_norm for term in terms):
                    return True

        return False

    def _rank_docs(
        self,
        docs: list[IndexedDoc],
        *,
        query: str,
        variants: list[str],
        previous_query: str,
        include_content: bool,
        match_mode: str,
        strict: bool,
    ) -> list[RankedDoc]:
        if not docs:
            return []

        file_names = [doc.file for doc in docs]
        file_scores = self._popularity.file_scores(file_names)
        query_file_scores = self._popularity.query_file_scores(query, file_names)
        prev_query_file_scores = (
            self._popularity.query_file_scores(previous_query, file_names) if previous_query else {}
        )

        ranked: list[RankedDoc] = []
        for doc in docs:
            if not self._doc_matches_mode(
                doc=doc,
                variants=variants,
                match_mode=match_mode,
                include_content=include_content,
                strict=strict,
            ):
                continue

            score, ratio, matched_variant, reasons = self._score_doc(
                doc=doc,
                query=query,
                variants=variants,
                include_content=include_content,
                match_mode=match_mode,
                strict=strict,
            )
            if score <= 0:
                continue

            popular_score = float(file_scores.get(doc.file, 0.0))
            query_file_score = float(query_file_scores.get(doc.file, 0.0))
            prev_query_score = float(prev_query_file_scores.get(doc.file, 0.0))

            score += min(30.0, math.log1p(popular_score) * 7.8)
            score += min(40.0, math.log1p(query_file_score) * 11.5)
            score += min(24.0, math.log1p(prev_query_score) * 8.2)

            if prev_query_score > 0:
                reasons.append("query_transition")
            if popular_score > 0:
                reasons.append("popular")

            ranked.append(
                RankedDoc(
                    doc=doc,
                    score=score,
                    fuzzy_ratio=ratio,
                    matched_variant=matched_variant,
                    reasons=self._dedupe(reasons),
                    popular_score=popular_score,
                    query_file_score=query_file_score,
                )
            )

        ranked.sort(key=lambda item: (item.score, item.query_file_score, item.popular_score), reverse=True)
        return ranked

    def _score_doc(
        self,
        *,
        doc: IndexedDoc,
        query: str,
        variants: list[str],
        include_content: bool,
        match_mode: str,
        strict: bool,
    ) -> tuple[float, float, str, list[str]]:
        allow_names = match_mode in {"all", "names"}
        allow_paths = match_mode in {"all", "names", "paths"}
        allow_sections = match_mode == "all"
        allow_content = include_content and match_mode in {"all", "content"}

        query_len = self._compact_len(query)
        near_threshold = 0.95 if strict else 0.93
        fuzzy_threshold = 0.86 if strict else 0.80
        if strict:
            soft_threshold = 0.77
        elif query_len <= 3:
            soft_threshold = 0.64
        else:
            soft_threshold = 0.68
        loose_threshold = 0.72 if strict else 0.58
        if strict:
            minimum_ratio = 0.66
        elif query_len <= 3:
            minimum_ratio = 0.30
        elif query_len <= 5:
            minimum_ratio = 0.36
        else:
            minimum_ratio = 0.42

        best_score = 0.0
        best_ratio = 0.0
        best_variant = query
        reasons: list[str] = []

        for variant in variants:
            if not variant:
                continue

            score = 0.0
            quality_ratio = 0.0
            local_reasons: list[str] = []
            direct_name_or_path_hit = False
            content_hit = False
            terms = split_terms(variant)
            title_token_ratio = self._best_token_ratio(variant, doc.title_terms) if allow_names else 0.0
            path_token_ratio = self._best_token_ratio(variant, doc.file_terms) if allow_paths else 0.0
            section_token_ratio = (
                self._best_token_ratio(variant, doc.section_terms) if allow_sections else 0.0
            )

            if allow_names:
                if doc.title_norm == variant:
                    score += 260.0
                    quality_ratio = max(quality_ratio, 1.0)
                    direct_name_or_path_hit = True
                    local_reasons.append("exact_title")
                elif doc.title_norm.startswith(variant):
                    score += 185.0
                    quality_ratio = max(quality_ratio, 0.94)
                    direct_name_or_path_hit = True
                    local_reasons.append("prefix_title")
                elif variant in doc.title_norm:
                    score += 136.0
                    quality_ratio = max(quality_ratio, 0.86)
                    direct_name_or_path_hit = True
                    local_reasons.append("title_match")
                if variant in doc.title_terms:
                    score += 144.0
                    quality_ratio = max(quality_ratio, 1.0)
                    direct_name_or_path_hit = True
                    local_reasons.append("title_match")

            if allow_paths:
                if doc.file_norm == variant:
                    score += 220.0
                    quality_ratio = max(quality_ratio, 1.0)
                    direct_name_or_path_hit = True
                    local_reasons.append("exact_path")
                elif doc.file_norm.startswith(variant):
                    score += 155.0
                    quality_ratio = max(quality_ratio, 0.93)
                    direct_name_or_path_hit = True
                    local_reasons.append("prefix_path")
                elif variant in doc.file_norm:
                    score += 112.0
                    quality_ratio = max(quality_ratio, 0.84)
                    direct_name_or_path_hit = True
                    local_reasons.append("path_match")
                if variant in doc.file_terms:
                    score += 126.0
                    quality_ratio = max(quality_ratio, 1.0)
                    direct_name_or_path_hit = True
                    local_reasons.append("path_match")

            if allow_sections:
                if doc.section_norm.startswith(variant):
                    score += 70.0
                    quality_ratio = max(quality_ratio, 0.8)
                    local_reasons.append("section_match")
                elif variant in doc.section_norm:
                    score += 45.0
                    quality_ratio = max(quality_ratio, 0.72)
                    local_reasons.append("section_soft_match")
                if variant in doc.section_terms:
                    score += 38.0
                    quality_ratio = max(quality_ratio, 0.9)
                    local_reasons.append("section_match")

            if allow_content:
                if variant in doc.text_norm:
                    score += 86.0
                    quality_ratio = max(quality_ratio, 0.9)
                    content_hit = True
                    local_reasons.append("content_match")
                elif terms and all(term in doc.text_norm for term in terms):
                    score += 48.0
                    quality_ratio = max(quality_ratio, 0.78)
                    content_hit = True
                    local_reasons.append("terms_all_matched")

            if match_mode != "content":
                title_ratio = SequenceMatcher(None, variant, doc.title_norm).ratio() if allow_names else 0.0
                path_ratio = SequenceMatcher(None, variant, doc.file_norm).ratio() if allow_paths else 0.0
                fuzzy_ratio = max(title_ratio, path_ratio, title_token_ratio, path_token_ratio)

                if fuzzy_ratio >= near_threshold:
                    score += fuzzy_ratio * 86.0
                    local_reasons.append("near_exact")
                elif fuzzy_ratio >= fuzzy_threshold:
                    score += fuzzy_ratio * 62.0
                    local_reasons.append("fuzzy")
                elif fuzzy_ratio >= soft_threshold:
                    score += fuzzy_ratio * 34.0
                    local_reasons.append("fuzzy_soft")
                elif not strict and fuzzy_ratio >= loose_threshold:
                    score += fuzzy_ratio * 16.0
                    local_reasons.append("fuzzy_loose")

                quality_ratio = max(quality_ratio, fuzzy_ratio)
                quality_ratio = max(quality_ratio, section_token_ratio * 0.9)

            if allow_content and not content_hit and terms and all(term in doc.text_norm for term in terms):
                score += 36.0
                quality_ratio = max(quality_ratio, 0.72)
                local_reasons.append("terms_all_matched")

            if strict and not direct_name_or_path_hit and not content_hit and quality_ratio < 0.90:
                score *= 0.45

            if not direct_name_or_path_hit and not content_hit and quality_ratio < minimum_ratio:
                score = 0.0

            if quality_ratio > 0:
                score += quality_ratio * (24.0 if strict else 18.0)
                score -= (1.0 - quality_ratio) * (116.0 if strict else 76.0)

            if match_mode == "content" and not content_hit:
                score = 0.0

            if variant != query and score > 0:
                score *= 0.9 if strict else 0.95
                local_reasons.append("layout_or_typo_variant")

            if score <= 0:
                continue

            if score > best_score:
                best_score = score
                best_ratio = quality_ratio
                best_variant = variant
                reasons = local_reasons

        return best_score, best_ratio, best_variant, reasons

    def _blend_ranked(self, ranked: list[RankedDoc], *, limit: int, query: str) -> list[RankedDoc]:
        if not ranked:
            return []
        if len(ranked) <= limit:
            return ranked

        popular_pool = ranked[: max(limit * 2, limit)]
        explore_pool = [item for item in ranked[limit:] if item.popular_score <= 0.0]
        if not explore_pool:
            return popular_pool[:limit]

        rng = random.Random(f"{query}:{limit}")
        rng.shuffle(explore_pool)

        out: list[RankedDoc] = []
        used: set[str] = set()
        explore_every = 4
        explore_idx = 0
        for idx, item in enumerate(popular_pool):
            if item.doc.file in used:
                continue
            out.append(item)
            used.add(item.doc.file)
            if len(out) >= limit:
                break
            if (idx + 1) % explore_every == 0 and explore_idx < len(explore_pool):
                candidate = explore_pool[explore_idx]
                explore_idx += 1
                if candidate.doc.file in used:
                    continue
                out.append(candidate)
                used.add(candidate.doc.file)
                if len(out) >= limit:
                    break

        if len(out) < limit:
            for item in ranked:
                if item.doc.file in used:
                    continue
                out.append(item)
                used.add(item.doc.file)
                if len(out) >= limit:
                    break

        return out[:limit]

    def _suggestion_payload(self, item: RankedDoc) -> dict[str, Any]:
        confidence = int(max(0.0, min(1.0, item.fuzzy_ratio)) * 100)
        error_pct = max(0, 100 - confidence)
        return {
            "title": item.doc.title,
            "file": item.doc.file,
            "section": item.doc.section,
            "score": round(item.score, 2),
            "confidence": confidence,
            "error_pct": error_pct,
            "popular": item.popular_score > 0.0,
            "match_places": self._match_places(item.reasons),
            "reasons": item.reasons,
        }

    def _search_payload(self, item: RankedDoc, variants: list[str]) -> dict[str, Any]:
        match_places = self._match_places(item.reasons)
        if "content" in match_places:
            snippet = self._snippet(item.doc.text, variants)
        elif "title" in match_places:
            snippet = f"Совпадение в названии: {item.doc.title}"
        elif "path" in match_places:
            snippet = f"Совпадение в пути: {item.doc.file}"
        elif "section" in match_places:
            snippet = f"Совпадение в разделе: {item.doc.section}"
        else:
            snippet = self._snippet(item.doc.text, variants)
        confidence = int(max(0.0, min(1.0, item.fuzzy_ratio)) * 100)
        error_pct = max(0, 100 - confidence)
        return {
            "title": item.doc.title,
            "file": item.doc.file,
            "section": item.doc.section,
            "score": round(item.score, 2),
            "confidence": confidence,
            "error_pct": error_pct,
            "snippet": snippet,
            "popular": item.popular_score > 0.0,
            "match_places": match_places,
            "matched_variant": item.matched_variant,
            "reasons": item.reasons,
        }

    def _snippet(self, text: str, variants: list[str]) -> str:
        source = text or ""
        source_flat = WHITESPACE_RE.sub(" ", source).strip()
        if not source_flat:
            return ""
        lower = source_flat.lower()
        best_idx = -1
        best_term = ""
        for term in variants:
            term_raw = (term or "").strip().lower()
            if not term_raw:
                continue
            idx = lower.find(term_raw)
            if idx < 0:
                continue
            if best_idx < 0 or idx < best_idx:
                best_idx = idx
                best_term = term_raw
        if best_idx < 0:
            return source_flat[: SNIPPET_RADIUS * 2].strip()

        start = max(0, best_idx - SNIPPET_RADIUS)
        end = min(len(source_flat), best_idx + len(best_term) + SNIPPET_RADIUS)
        snippet = source_flat[start:end].strip()
        if start > 0:
            snippet = f"...{snippet}"
        if end < len(source_flat):
            snippet = f"{snippet}..."
        return snippet

    def _related_queries(self, query: str, *, limit: int = 6) -> list[str]:
        normalized = normalize_text(query)
        transition_related = self._popularity.related_queries(normalized, limit=limit)
        prefix_related = self._popularity.top_queries(normalized, limit=limit + 4)
        out: list[str] = []
        seen: set[str] = set()

        for value, _score in transition_related + prefix_related:
            candidate = normalize_text(value)
            if not candidate or candidate in seen or candidate == normalized:
                continue
            seen.add(candidate)
            out.append(candidate)
            if len(out) >= limit:
                break
        return out

    def _dedupe(self, values: list[str]) -> list[str]:
        out: list[str] = []
        seen: set[str] = set()
        for value in values:
            if not value or value in seen:
                continue
            out.append(value)
            seen.add(value)
        return out

    def _match_places(self, reasons: list[str]) -> list[str]:
        places: list[str] = []
        mapping = [
            ("title", {"exact_title", "prefix_title", "title_match"}),
            ("path", {"exact_path", "prefix_path", "path_match"}),
            ("section", {"section_match", "section_soft_match"}),
            ("content", {"content_match", "terms_all_matched", "blob_match"}),
        ]
        reasons_set = set(reasons or [])
        for place, reason_names in mapping:
            if reasons_set.intersection(reason_names):
                places.append(place)
        if (
            "fuzzy" in reasons_set
            or "fuzzy_soft" in reasons_set
            or "fuzzy_loose" in reasons_set
            or "near_exact" in reasons_set
        ):
            if "title" not in places:
                places.append("title")
            if "path" not in places:
                places.append("path")
        return places

    def _compact_len(self, value: str) -> int:
        return len(str(value or "").replace(" ", ""))

    def _best_token_ratio(self, term: str, tokens: tuple[str, ...]) -> float:
        needle = str(term or "").strip()
        if not needle or not tokens:
            return 0.0
        best = 0.0
        for token in tokens:
            if not token:
                continue
            if token == needle:
                return 1.0
            ratio = SequenceMatcher(None, needle, token).ratio()
            if ratio > best:
                best = ratio
        return best


_SERVICE_CACHE: dict[tuple[str | None, int], DocsSearchService] = {}
_CACHE_LOCK = threading.Lock()


def get_docs_search_service(redis_url: str | None, max_doc_chars: int) -> DocsSearchService:
    key = (redis_url, int(max_doc_chars))
    with _CACHE_LOCK:
        service = _SERVICE_CACHE.get(key)
        if service is None:
            service = DocsSearchService(redis_url=redis_url, max_doc_chars=max_doc_chars)
            _SERVICE_CACHE[key] = service
        return service
