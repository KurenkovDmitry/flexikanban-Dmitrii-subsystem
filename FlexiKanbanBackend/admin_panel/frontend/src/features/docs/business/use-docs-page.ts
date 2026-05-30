import type { MouseEvent } from 'react';
import { useEffect, useRef, useState } from 'react';

import { fetchDocsIndex, fetchDocsSearch, fetchDocsSuggest, fetchDocView, sendDocsFeedback } from '../api/docs-api';
import { DOCS_OVERVIEW_FILE, DOCS_OVERVIEW_ITEM } from '../overview/system-map.data';
import type {
  DocsFeedbackEvent,
  DocsIndexItem,
  DocsSearchMatch,
  DocsSearchResult,
  DocsSuggestItem,
} from '../types/docs.types';

interface DocsGroup {
  section: string;
  items: DocsIndexItem[];
}

interface TocItem {
  id: string;
  label: string;
  level: number;
}

interface OpenDocumentOptions {
  query?: string;
  feedbackEvent?: DocsFeedbackEvent;
}

function normalizeText(value: string): string {
  return value.trim().toLowerCase();
}

function slugify(value: string): string {
  return value
    .toString()
    .trim()
    .toLowerCase()
    .replace(/[^\p{L}\p{N}\s-]/gu, '')
    .replace(/\s+/g, '-')
    .replace(/-+/g, '-')
    .replace(/^-+|-+$/g, '');
}

function matchesFilter(doc: DocsIndexItem, query: string): boolean {
  if (!query) {
    return true;
  }

  const haystack = `${doc.title} ${doc.file} ${doc.section}`.toLowerCase();
  return haystack.includes(query);
}

function compareDocs(left: DocsIndexItem, right: DocsIndexItem): number {
  if (left.file === DOCS_OVERVIEW_FILE) {
    return -1;
  }
  if (right.file === DOCS_OVERVIEW_FILE) {
    return 1;
  }
  return left.file.localeCompare(right.file);
}

function compareSections(left: string, right: string): number {
  if (left === DOCS_OVERVIEW_ITEM.section) {
    return -1;
  }
  if (right === DOCS_OVERVIEW_ITEM.section) {
    return 1;
  }
  return left.localeCompare(right);
}

function mergeDocsIndex(docs: DocsIndexItem[]): DocsIndexItem[] {
  const withoutOverview = docs.filter((doc) => doc.file !== DOCS_OVERVIEW_FILE);
  return [DOCS_OVERVIEW_ITEM, ...withoutOverview.sort(compareDocs)];
}

function groupDocs(docs: DocsIndexItem[]): DocsGroup[] {
  const groups = new Map<string, DocsIndexItem[]>();
  docs.forEach((doc) => {
    const current = groups.get(doc.section) || [];
    current.push(doc);
    groups.set(doc.section, current);
  });

  return Array.from(groups.entries())
    .sort(([left], [right]) => compareSections(left, right))
    .map(([section, items]) => ({
      section,
      items: items.slice().sort(compareDocs),
    }));
}

function buildStandaloneUrl(): string {
  const baseUrl = import.meta.env.BASE_URL || '/';
  const normalizedBase = baseUrl.endsWith('/') ? baseUrl.slice(0, -1) : baseUrl;
  return `${normalizedBase || ''}/docs`;
}

/**
 * Drive the native React docs workspace with legacy-like search ergonomics.
 */
export function useDocsPage() {
  const [docs, setDocs] = useState<DocsIndexItem[]>([]);
  const [activeFile, setActiveFile] = useState('');
  const [activeHtml, setActiveHtml] = useState('');
  const [status, setStatus] = useState('Загрузка списка документов...');
  const [filterQuery, setFilterQuery] = useState('');
  const [localSuggestions, setLocalSuggestions] = useState<DocsSuggestItem[]>([]);
  const [searchQuery, setSearchQuery] = useState('');
  const [searchMatch, setSearchMatch] = useState<DocsSearchMatch>('all');
  const [searchStrict, setSearchStrict] = useState(false);
  const [searchResults, setSearchResults] = useState<DocsSearchResult[]>([]);
  const [searchSuggestions, setSearchSuggestions] = useState<DocsSuggestItem[]>([]);
  const [relatedQueries, setRelatedQueries] = useState<string[]>([]);
  const [loadingDocument, setLoadingDocument] = useState(false);
  const [loadingSearch, setLoadingSearch] = useState(false);
  const [searchHasMore, setSearchHasMore] = useState(false);
  const [searchOffset, setSearchOffset] = useState(0);
  const [pendingAnchor, setPendingAnchor] = useState('');
  const [tocItems, setTocItems] = useState<TocItem[]>([]);
  const [tocOpen, setTocOpen] = useState(true);
  const cacheRef = useRef<Record<string, string>>({});
  const viewerRef = useRef<HTMLDivElement | null>(null);
  const standaloneUrl = buildStandaloneUrl();

  function trackFeedback(event: DocsFeedbackEvent, file = '', query = '') {
    void sendDocsFeedback({ event, file, query }).catch(() => {
      // Keep docs navigation responsive even when popularity tracking is unavailable.
    });
  }

  function scrollToAnchor(anchor: string) {
    const viewer = viewerRef.current;
    if (!anchor || !viewer) {
      return;
    }

    const escaped =
      typeof CSS !== 'undefined' && typeof CSS.escape === 'function'
        ? CSS.escape(anchor)
        : anchor.replace(/"/g, '\\"');
    const target =
      viewer.querySelector<HTMLElement>(`#${escaped}`) ||
      viewer.querySelector<HTMLElement>(`[id="${anchor.replace(/"/g, '\\"')}"]`);

    if (!target) {
      return;
    }

    const viewerRect = viewer.getBoundingClientRect();
    const targetRect = target.getBoundingClientRect();
    const nextTop = viewer.scrollTop + targetRect.top - viewerRect.top - 16;
    viewer.scrollTo({ top: Math.max(nextTop, 0), behavior: 'smooth' });
  }

  async function openDocument(file: string, anchor = '', options: OpenDocumentOptions = {}) {
    if (!file) {
      return;
    }

    if (options.feedbackEvent) {
      trackFeedback(options.feedbackEvent, file, options.query || '');
    }

    setActiveFile(file);
    setPendingAnchor(anchor);
    if (file === DOCS_OVERVIEW_FILE) {
      setActiveHtml('');
      setLoadingDocument(false);
      setStatus('Открыта стартовая страница со структурной схемой проекта.');
      setPendingAnchor('');
      return;
    }

    setLoadingDocument(true);
    setStatus(`Открываем ${file}...`);
    if (!anchor) {
      viewerRef.current?.scrollTo({ top: 0, behavior: 'auto' });
    }

    try {
      const cached = cacheRef.current[file];
      if (cached) {
        setActiveHtml(cached);
      } else {
        const payload = await fetchDocView(file);
        cacheRef.current[file] = payload.html || '<p><em>Документ пуст.</em></p>';
        setActiveHtml(cacheRef.current[file]);
      }
      setStatus(`Документ ${file} загружен.`);
    } catch (error) {
      const message = error instanceof Error ? error.message : 'Не удалось открыть документ.';
      setActiveHtml('<p><em>Не удалось открыть документ.</em></p>');
      setStatus(message);
    } finally {
      setLoadingDocument(false);
    }
  }

  async function loadDocsIndex() {
    setStatus('Загрузка списка документов...');
    try {
      const payload = await fetchDocsIndex();
      const items = mergeDocsIndex(payload.docs || []);
      setDocs(items);
      if (!activeFile) {
        await openDocument(DOCS_OVERVIEW_FILE);
      } else {
        setStatus(`Документов доступно: ${items.length}.`);
      }
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось загрузить список документов.');
    }
  }

  async function loadLocalSuggestions(query: string) {
    const normalizedQuery = query.trim();
    if (normalizedQuery.length < 2) {
      setLocalSuggestions([]);
      return;
    }

    try {
      const payload = await fetchDocsSuggest(normalizedQuery, {
        scope: 'local',
        limit: 12,
        match: 'names',
        strict: false,
      });
      setLocalSuggestions(payload.suggestions || []);
    } catch {
      setLocalSuggestions([]);
    }
  }

  async function runSearch(options: { reset: boolean; query?: string }) {
    const normalizedQuery = (options.query ?? searchQuery).trim();
    if (normalizedQuery.length < 2) {
      setSearchResults([]);
      setSearchSuggestions([]);
      setRelatedQueries([]);
      setSearchHasMore(false);
      setSearchOffset(0);
      setStatus('Введите минимум 2 символа для глобального поиска по документации.');
      return;
    }

    const nextOffset = options.reset ? 0 : searchOffset;
    setLoadingSearch(true);
    setStatus(`Ищем "${normalizedQuery}" по документации...`);

    try {
      const [searchPayload, suggestPayload] = await Promise.all([
        fetchDocsSearch(normalizedQuery, {
          limit: 10,
          offset: nextOffset,
          track: options.reset,
          match: searchMatch,
          strict: searchStrict,
        }),
        fetchDocsSuggest(normalizedQuery, {
          scope: 'global',
          limit: 12,
          match: searchMatch,
          strict: searchStrict,
        }),
      ]);

      const nextResults = searchPayload.results || [];
      setSearchResults((current) => (options.reset ? nextResults : current.concat(nextResults)));
      setSearchSuggestions(suggestPayload.suggestions || searchPayload.suggestions || []);
      setRelatedQueries(suggestPayload.related_queries || searchPayload.related_queries || []);
      setSearchHasMore(Boolean(searchPayload.has_more));
      setSearchOffset(nextOffset + nextResults.length);
      setStatus(`Найдено результатов: ${searchPayload.total || 0}.`);
    } catch (error) {
      setSearchResults([]);
      setSearchSuggestions([]);
      setRelatedQueries([]);
      setSearchHasMore(false);
      setSearchOffset(0);
      setStatus(error instanceof Error ? error.message : 'Не удалось выполнить поиск по документации.');
    } finally {
      setLoadingSearch(false);
    }
  }

  function clearSearch() {
    setSearchQuery('');
    setSearchResults([]);
    setSearchSuggestions([]);
    setRelatedQueries([]);
    setSearchHasMore(false);
    setSearchOffset(0);
    setStatus('Поиск по документации очищен.');
  }

  function handleDocumentNavigation(file: string, anchor = '') {
    void openDocument(file, anchor);
  }

  function handleSuggestionPick(item: DocsSuggestItem, query: string) {
    setLocalSuggestions([]);
    void openDocument(item.file, '', { feedbackEvent: 'suggest_click', query });
  }

  function handleSearchOpen(file: string, query = searchQuery) {
    void openDocument(file, '', { feedbackEvent: 'search_open', query });
  }

  function toggleToc() {
    setTocOpen((current) => !current);
  }

  function handleTocNavigation(anchor: string) {
    scrollToAnchor(anchor);
  }

  function handleViewerClick(event: MouseEvent<HTMLDivElement>) {
    const target = event.target as HTMLElement | null;
    const docLink = target?.closest<HTMLElement>('[data-doc]');
    if (docLink) {
      const file = docLink.dataset.doc || '';
      const anchor = docLink.dataset.anchor || '';
      if (file) {
        event.preventDefault();
        handleDocumentNavigation(file, anchor);
      }
      return;
    }

    const anchorLink = target?.closest<HTMLAnchorElement>('a[href^="#"]');
    if (!anchorLink) {
      return;
    }

    const href = anchorLink.getAttribute('href') || '';
    const rawAnchor = href.replace(/^#/, '');
    if (!rawAnchor) {
      return;
    }

    event.preventDefault();
    try {
      scrollToAnchor(decodeURIComponent(rawAnchor));
    } catch {
      scrollToAnchor(rawAnchor);
    }
  }

  useEffect(() => {
    void loadDocsIndex();
  }, []);

  useEffect(() => {
    const timeoutId = window.setTimeout(() => {
      void loadLocalSuggestions(filterQuery);
    }, 170);

    return () => {
      window.clearTimeout(timeoutId);
    };
  }, [filterQuery]);

  useEffect(() => {
    const normalizedQuery = searchQuery.trim();
    if (!normalizedQuery) {
      setSearchSuggestions([]);
      setRelatedQueries([]);
      return;
    }

    const timeoutId = window.setTimeout(() => {
      void runSearch({ reset: true, query: normalizedQuery });
    }, 220);

    return () => {
      window.clearTimeout(timeoutId);
    };
  }, [searchMatch, searchQuery, searchStrict]);

  useEffect(() => {
    if (!viewerRef.current) {
      setTocItems([]);
      return;
    }

    const headings = Array.from(viewerRef.current.querySelectorAll<HTMLHeadingElement>('h1, h2, h3, h4'));
    if (!headings.length) {
      setTocItems([]);
      return;
    }

    const usedIds = new Set<string>();
    const nextItems = headings.map((heading) => {
      const baseId = slugify(heading.textContent || '') || 'section';
      let nextId = heading.id || baseId;
      let suffix = 2;
      while (usedIds.has(nextId)) {
        nextId = `${baseId}-${suffix}`;
        suffix += 1;
      }
      heading.id = nextId;
      usedIds.add(nextId);

      return {
        id: nextId,
        label: heading.textContent?.trim() || 'Без названия',
        level: Number(heading.tagName.slice(1)),
      };
    });

    setTocItems(nextItems);
  }, [activeHtml]);

  useEffect(() => {
    if (!pendingAnchor) {
      return;
    }

    try {
      scrollToAnchor(decodeURIComponent(pendingAnchor));
    } catch {
      scrollToAnchor(pendingAnchor);
    }
    setPendingAnchor('');
  }, [activeHtml, pendingAnchor]);

  const filteredDocs = docs.filter((doc) => matchesFilter(doc, normalizeText(filterQuery)));
  const groupedDocs = groupDocs(filteredDocs);

  return {
    activeFile,
    activeHtml,
    clearSearch,
    filterQuery,
    groupedDocs,
    handleDocumentNavigation,
    handleSearchOpen,
    handleSuggestionPick,
    handleTocNavigation,
    handleViewerClick,
    loadingDocument,
    loadingSearch,
    localSuggestions,
    relatedQueries,
    runSearch,
    searchHasMore,
    searchMatch,
    searchQuery,
    searchResults,
    searchStrict,
    searchSuggestions,
    setFilterQuery,
    setSearchMatch,
    setSearchQuery,
    setSearchStrict,
    standaloneUrl,
    status,
    tocItems,
    tocOpen,
    toggleToc,
    viewerRef,
  };
}
