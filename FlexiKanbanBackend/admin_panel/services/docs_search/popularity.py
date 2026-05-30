"""Popularity storage for docs search (Redis with in-memory fallback)."""

from __future__ import annotations

import hashlib
import threading
from collections import Counter, defaultdict
from typing import Iterable

try:
    import redis as redis_lib
except Exception:  # pragma: no cover - optional dependency
    redis_lib = None


class InMemoryPopularityStore:
    """Fallback popularity storage when Redis is unavailable."""

    def __init__(self) -> None:
        self._lock = threading.RLock()
        self._file_hits: Counter[str] = Counter()
        self._query_hits: Counter[str] = Counter()
        self._query_to_files: dict[str, Counter[str]] = defaultdict(Counter)
        self._query_to_queries: dict[str, Counter[str]] = defaultdict(Counter)

    def bump_query(self, query: str) -> None:
        if not query:
            return
        with self._lock:
            self._query_hits[query] += 1

    def bump_file(self, file: str) -> None:
        if not file:
            return
        with self._lock:
            self._file_hits[file] += 1

    def bump_query_file(self, query: str, file: str) -> None:
        if not query or not file:
            return
        with self._lock:
            self._query_to_files[query][file] += 1

    def bump_query_transition(self, previous: str, current: str) -> None:
        if not previous or not current or previous == current:
            return
        with self._lock:
            self._query_to_queries[previous][current] += 1

    def file_scores(self, files: Iterable[str]) -> dict[str, float]:
        with self._lock:
            return {file: float(self._file_hits.get(file, 0)) for file in files}

    def query_file_scores(self, query: str, files: Iterable[str]) -> dict[str, float]:
        if not query:
            return {file: 0.0 for file in files}
        with self._lock:
            counter = self._query_to_files.get(query, Counter())
            return {file: float(counter.get(file, 0)) for file in files}

    def related_queries(self, query: str, limit: int = 5) -> list[tuple[str, float]]:
        if not query:
            return []
        with self._lock:
            items = self._query_to_queries.get(query, Counter()).most_common(max(limit, 1))
        return [(value, float(score)) for value, score in items]

    def top_queries(self, prefix: str, limit: int = 8) -> list[tuple[str, float]]:
        needle = (prefix or "").strip().lower()
        with self._lock:
            items = sorted(self._query_hits.items(), key=lambda item: item[1], reverse=True)
        out: list[tuple[str, float]] = []
        for query, score in items:
            if needle and not query.startswith(needle):
                continue
            out.append((query, float(score)))
            if len(out) >= max(limit, 1):
                break
        return out


class RedisPopularityStore:
    """Redis-backed popularity storage with lightweight sorted sets."""

    FILES_KEY = "docs:search:files"
    QUERIES_KEY = "docs:search:queries"
    TTL_SECONDS = 60 * 60 * 24 * 30

    def __init__(self, url: str) -> None:
        if redis_lib is None:  # pragma: no cover - optional dependency
            raise RuntimeError("redis package is not installed")
        self._client = redis_lib.Redis.from_url(url, decode_responses=True)
        self._client.ping()

    def _q_files_key(self, query: str) -> str:
        digest = hashlib.sha1(query.encode("utf-8")).hexdigest()
        return f"docs:search:qf:{digest}"

    def _q_next_key(self, query: str) -> str:
        digest = hashlib.sha1(query.encode("utf-8")).hexdigest()
        return f"docs:search:qq:{digest}"

    def bump_query(self, query: str) -> None:
        if not query:
            return
        self._client.zincrby(self.QUERIES_KEY, 1.0, query)

    def bump_file(self, file: str) -> None:
        if not file:
            return
        self._client.zincrby(self.FILES_KEY, 1.0, file)

    def bump_query_file(self, query: str, file: str) -> None:
        if not query or not file:
            return
        key = self._q_files_key(query)
        pipe = self._client.pipeline()
        pipe.zincrby(key, 1.0, file)
        pipe.expire(key, self.TTL_SECONDS)
        pipe.execute()

    def bump_query_transition(self, previous: str, current: str) -> None:
        if not previous or not current or previous == current:
            return
        key = self._q_next_key(previous)
        pipe = self._client.pipeline()
        pipe.zincrby(key, 1.0, current)
        pipe.expire(key, self.TTL_SECONDS)
        pipe.execute()

    def file_scores(self, files: Iterable[str]) -> dict[str, float]:
        files_list = list(files)
        if not files_list:
            return {}
        pipe = self._client.pipeline()
        for file in files_list:
            pipe.zscore(self.FILES_KEY, file)
        values = pipe.execute()
        out: dict[str, float] = {}
        for file, score in zip(files_list, values):
            out[file] = float(score or 0.0)
        return out

    def query_file_scores(self, query: str, files: Iterable[str]) -> dict[str, float]:
        files_list = list(files)
        if not files_list:
            return {}
        if not query:
            return {file: 0.0 for file in files_list}
        key = self._q_files_key(query)
        pipe = self._client.pipeline()
        for file in files_list:
            pipe.zscore(key, file)
        values = pipe.execute()
        out: dict[str, float] = {}
        for file, score in zip(files_list, values):
            out[file] = float(score or 0.0)
        return out

    def related_queries(self, query: str, limit: int = 5) -> list[tuple[str, float]]:
        if not query:
            return []
        key = self._q_next_key(query)
        raw = self._client.zrevrange(key, 0, max(limit, 1) - 1, withscores=True)
        return [(value, float(score)) for value, score in raw]

    def top_queries(self, prefix: str, limit: int = 8) -> list[tuple[str, float]]:
        needle = (prefix or "").strip().lower()
        # Read a wider window and filter by prefix on application side.
        raw = self._client.zrevrange(self.QUERIES_KEY, 0, 199, withscores=True)
        out: list[tuple[str, float]] = []
        for query, score in raw:
            if needle and not str(query).startswith(needle):
                continue
            out.append((str(query), float(score)))
            if len(out) >= max(limit, 1):
                break
        return out


class HybridPopularityStore:
    """Uses Redis when possible and always mirrors to in-memory fallback."""

    def __init__(self, redis_url: str | None) -> None:
        self._fallback = InMemoryPopularityStore()
        self._redis = None
        if redis_url:
            try:
                self._redis = RedisPopularityStore(redis_url)
            except Exception:
                self._redis = None

    def _safe_call(self, method: str, *args, **kwargs):
        redis_store = self._redis
        if redis_store is None:
            return None
        try:
            fn = getattr(redis_store, method)
            return fn(*args, **kwargs)
        except Exception:
            self._redis = None
            return None

    def bump_query(self, query: str) -> None:
        self._fallback.bump_query(query)
        self._safe_call("bump_query", query)

    def bump_file(self, file: str) -> None:
        self._fallback.bump_file(file)
        self._safe_call("bump_file", file)

    def bump_query_file(self, query: str, file: str) -> None:
        self._fallback.bump_query_file(query, file)
        self._safe_call("bump_query_file", query, file)

    def bump_query_transition(self, previous: str, current: str) -> None:
        self._fallback.bump_query_transition(previous, current)
        self._safe_call("bump_query_transition", previous, current)

    def file_scores(self, files: Iterable[str]) -> dict[str, float]:
        redis_scores = self._safe_call("file_scores", files)
        if isinstance(redis_scores, dict):
            return redis_scores
        return self._fallback.file_scores(files)

    def query_file_scores(self, query: str, files: Iterable[str]) -> dict[str, float]:
        redis_scores = self._safe_call("query_file_scores", query, files)
        if isinstance(redis_scores, dict):
            return redis_scores
        return self._fallback.query_file_scores(query, files)

    def related_queries(self, query: str, limit: int = 5) -> list[tuple[str, float]]:
        redis_items = self._safe_call("related_queries", query, limit)
        if isinstance(redis_items, list):
            return redis_items
        return self._fallback.related_queries(query, limit)

    def top_queries(self, prefix: str, limit: int = 8) -> list[tuple[str, float]]:
        redis_items = self._safe_call("top_queries", prefix, limit)
        if isinstance(redis_items, list):
            return redis_items
        return self._fallback.top_queries(prefix, limit)

