/* ======================================================
   Docs Search Assist (custom suggestions + global search panel)
   ====================================================== */
(function initDocsSuggestModule(global) {
  "use strict";

  function debounce(fn, waitMs) {
    let timer = null;
    return function debounced(...args) {
      if (timer) {
        clearTimeout(timer);
      }
      timer = setTimeout(() => fn.apply(this, args), waitMs);
    };
  }

  function escapeHtml(value) {
    return String(value || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;");
  }

  async function fetchJson(url, options) {
    const res = await fetch(url, options);
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
      const message = data?.error || `HTTP ${res.status}`;
      throw new Error(message);
    }
    return data;
  }

  function reasonLabel(reason) {
    const mapping = {
      exact_title: "Точное совпадение",
      exact_path: "Точный путь",
      prefix_title: "Префикс",
      prefix_path: "Префикс пути",
      title_match: "Совпадение заголовка",
      path_match: "Совпадение пути",
      section_match: "Совпадение раздела",
      section_soft_match: "Похожий раздел",
      content_match: "Контент",
      blob_match: "Индекс",
      near_exact: "Почти точное",
      fuzzy: "Опечатка",
      fuzzy_soft: "Похоже",
      fuzzy_loose: "Слабое совпадение",
      layout_or_typo_variant: "Раскладка/ошибка",
      query_transition: "Часто ищут после",
      popular: "Популярное",
      terms_all_matched: "Полный набор терминов",
    };
    return mapping[reason] || "";
  }

  function placeLabel(place) {
    const mapping = {
      title: "название",
      path: "путь",
      section: "раздел",
      content: "содержимое",
    };
    return mapping[String(place || "").toLowerCase()] || "";
  }

  function formatMatchPlaces(item) {
    const matchPlaces = Array.isArray(item?.match_places) ? item.match_places : [];
    const labels = matchPlaces.map((place) => placeLabel(place)).filter(Boolean);
    if (!labels.length) {
      return "";
    }
    return labels.join(", ");
  }

  function buildBadges(item) {
    const badges = [];
    if (item?.popular) {
      badges.push('<span class="docs-suggest-badge docs-suggest-badge--popular">Популярное</span>');
    } else {
      badges.push('<span class="docs-suggest-badge docs-suggest-badge--explore">Редкое</span>');
    }
    const reasons = Array.isArray(item?.reasons) ? item.reasons : [];
    reasons.slice(0, 2).forEach((reason) => {
      const label = reasonLabel(reason);
      if (!label) {
        return;
      }
      badges.push(`<span class="docs-suggest-badge">${escapeHtml(label)}</span>`);
    });
    if (Number.isFinite(item?.error_pct) && item.error_pct > 0 && item.error_pct <= 60) {
      badges.push(
        `<span class="docs-suggest-badge docs-suggest-badge--soft">~ошибка ${escapeHtml(item.error_pct)}%</span>`
      );
    }
    return badges.join("");
  }

  function createLocalSuggestController(options) {
    const inputEl = options?.inputEl;
    const onPick = options?.onPick;
    if (!inputEl || typeof onPick !== "function") {
      return null;
    }

    const fetchSuggestions = options.fetchSuggestions;
    const onFeedback = options.onFeedback;
    const container = document.createElement("div");
    container.className = "docs-suggest-box";
    container.hidden = true;
    inputEl.parentElement?.appendChild(container);

    let items = [];
    let activeIndex = -1;
    let lastQuery = "";
    let requestSeq = 0;

    function hide() {
      items = [];
      activeIndex = -1;
      container.hidden = true;
      container.innerHTML = "";
    }

    function select(index) {
      const item = items[index];
      if (!item) {
        return;
      }
      hide();
      onPick(item, lastQuery);
      if (typeof onFeedback === "function") {
        onFeedback({ event: "suggest_click", file: item.file, query: lastQuery });
      }
    }

    function render() {
      if (!items.length) {
        hide();
        return;
      }
      container.hidden = false;
      container.innerHTML = items
        .map((item, index) => {
          const activeClass = index === activeIndex ? " active" : "";
          return `
            <button type="button" class="docs-suggest-item${activeClass}" data-index="${index}">
              <span class="docs-suggest-title">${escapeHtml(item.title || item.file || "Документ")}</span>
              <span class="docs-suggest-meta">${escapeHtml(item.file || "")}</span>
              <span class="docs-suggest-hit">${escapeHtml(formatMatchPlaces(item) || "где найдено: не указано")}</span>
              <span class="docs-suggest-badges">${buildBadges(item)}</span>
            </button>
          `;
        })
        .join("");

      container.querySelectorAll(".docs-suggest-item[data-index]").forEach((node) => {
        node.addEventListener("click", () => {
          const idx = Number(node.getAttribute("data-index"));
          if (Number.isInteger(idx)) {
            select(idx);
          }
        });
      });
    }

    const requestSuggestions = debounce(async (query) => {
      const normalized = (query || "").trim();
      lastQuery = normalized;
      if (normalized.length < 2 || typeof fetchSuggestions !== "function") {
        hide();
        return;
      }
      const seq = ++requestSeq;
      try {
        const payload = await fetchSuggestions(normalized, "local", 12);
        if (seq !== requestSeq) {
          return;
        }
        items = Array.isArray(payload?.suggestions) ? payload.suggestions : [];
        activeIndex = items.length ? 0 : -1;
        render();
      } catch (_error) {
        if (seq !== requestSeq) {
          return;
        }
        hide();
      }
    }, 170);

    inputEl.addEventListener("input", () => requestSuggestions(inputEl.value || ""));
    inputEl.addEventListener("keydown", (event) => {
      if (container.hidden || !items.length) {
        return;
      }
      if (event.key === "ArrowDown") {
        event.preventDefault();
        activeIndex = Math.min(items.length - 1, activeIndex + 1);
        render();
        return;
      }
      if (event.key === "ArrowUp") {
        event.preventDefault();
        activeIndex = Math.max(0, activeIndex - 1);
        render();
        return;
      }
      if (event.key === "Enter" && activeIndex >= 0) {
        event.preventDefault();
        select(activeIndex);
        return;
      }
      if (event.key === "Escape") {
        hide();
      }
    });

    document.addEventListener("click", (event) => {
      if (event.target === inputEl || container.contains(event.target)) {
        return;
      }
      hide();
    });

    return { hide };
  }

  function openGlobalSearchPanel(options) {
    const hostEl = options?.hostEl;
    if (!hostEl) {
      return;
    }
    const onOpenDoc = options?.onOpenDoc;
    const onFeedback = options?.onFeedback;
    const fetchSearch = options?.fetchSearch;
    const fetchSuggestions = options?.fetchSuggestions;
    const initialQuery = (options?.initialQuery || "").trim();

    hostEl.innerHTML = `
      <section class="docs-global-search">
        <div class="docs-global-search-row">
          <input id="docs-global-query" class="docs-global-search-input" type="search" placeholder="Поиск по документации..." />
          <button id="docs-global-search-btn" class="secondary" type="button">Найти</button>
        </div>
        <div class="docs-global-filters">
          <label class="docs-global-filter">
            Поле
            <select id="docs-global-match">
              <option value="all">Все</option>
              <option value="names">Только названия</option>
              <option value="content">Только содержимое</option>
              <option value="paths">Только пути</option>
            </select>
          </label>
          <label class="docs-global-filter docs-global-filter--check">
            <input id="docs-global-strict" type="checkbox" />
            Строгий поиск
          </label>
        </div>
        <div id="docs-global-related" class="docs-global-related"></div>
        <div id="docs-global-suggest" class="docs-global-suggest"></div>
        <div id="docs-global-results" class="docs-global-results"></div>
        <div class="docs-global-more-wrap">
          <button id="docs-global-more" class="secondary docs-global-more" type="button" hidden>Показать ещё</button>
        </div>
        <div id="docs-global-lazy" class="docs-global-lazy-anchor" aria-hidden="true"></div>
      </section>
    `;

    const input = hostEl.querySelector("#docs-global-query");
    const btn = hostEl.querySelector("#docs-global-search-btn");
    const matchSelect = hostEl.querySelector("#docs-global-match");
    const strictToggle = hostEl.querySelector("#docs-global-strict");
    const relatedEl = hostEl.querySelector("#docs-global-related");
    const suggestEl = hostEl.querySelector("#docs-global-suggest");
    const resultsEl = hostEl.querySelector("#docs-global-results");
    const moreBtn = hostEl.querySelector("#docs-global-more");
    const lazyAnchor = hostEl.querySelector("#docs-global-lazy");

    let state = {
      query: "",
      offset: 0,
      limit: 10,
      hasMore: false,
      loading: false,
      trackedQueries: new Set(),
      match: "all",
      strict: false,
    };

    let observer = null;
    if ("IntersectionObserver" in window && lazyAnchor) {
      observer = new IntersectionObserver((entries) => {
        const hasVisibleEntry = entries.some((entry) => entry.isIntersecting);
        if (!hasVisibleEntry || state.loading || !state.hasMore) {
          return;
        }
        runSearch({ reset: false });
      });
    }

    function currentSearchOptions() {
      return {
        match: state.match,
        strict: state.strict,
      };
    }

    function syncLazyState() {
      if (moreBtn) {
        moreBtn.hidden = !state.hasMore;
      }
      if (!observer || !lazyAnchor) {
        return;
      }
      observer.disconnect();
      if (state.hasMore) {
        observer.observe(lazyAnchor);
      }
    }

    function renderRelated(related) {
      if (!Array.isArray(related) || related.length === 0) {
        relatedEl.innerHTML = "";
        return;
      }
      relatedEl.innerHTML = related
        .slice(0, 10)
        .map(
          (query) =>
            `<button type="button" class="docs-related-chip" data-query="${escapeHtml(query)}">${escapeHtml(query)}</button>`
        )
        .join("");
      relatedEl.querySelectorAll(".docs-related-chip").forEach((chip) => {
        chip.addEventListener("click", () => {
          const value = chip.getAttribute("data-query") || "";
          input.value = value;
          runSearch({ reset: true });
        });
      });
    }

    function renderSuggestions(suggestions) {
      if (!Array.isArray(suggestions) || suggestions.length === 0) {
        suggestEl.innerHTML = "";
        return;
      }
      suggestEl.innerHTML = suggestions
        .slice(0, 12)
        .map((item) => {
          return `
            <button type="button" class="docs-global-suggest-item" data-file="${escapeHtml(item.file || "")}">
              <span class="docs-suggest-title">${escapeHtml(item.title || item.file || "Документ")}</span>
              <span class="docs-suggest-meta">${escapeHtml(item.file || "")}</span>
              <span class="docs-suggest-badges">${buildBadges(item)}</span>
            </button>
          `;
        })
        .join("");
      suggestEl.querySelectorAll(".docs-global-suggest-item[data-file]").forEach((item) => {
        item.addEventListener("click", () => {
          const file = item.getAttribute("data-file");
          if (!file || typeof onOpenDoc !== "function") {
            return;
          }
          if (typeof onFeedback === "function") {
            onFeedback({ event: "suggest_click", query: state.query, file });
          }
          onOpenDoc(file, state.query);
        });
      });
    }

    function appendResults(results, replace) {
      if (replace) {
        resultsEl.innerHTML = "";
      }
      if (!Array.isArray(results) || results.length === 0) {
        if (replace) {
          resultsEl.innerHTML = '<p class="docs-placeholder">Ничего не найдено.</p>';
        }
        return;
      }

      const html = results
        .map((item) => {
          const title = escapeHtml(item.title || item.file || "Документ");
          const file = escapeHtml(item.file || "");
          const snippet = escapeHtml(item.snippet || "");
          const whereLabel = formatMatchPlaces(item) || "не указано";
          const errorLabel =
            Number.isFinite(item.error_pct) && item.error_pct >= 0 ? `${item.error_pct}%` : "n/a";
          return `
            <article class="docs-global-result">
              <header>
                <strong>${title}</strong>
                <small class="docs-file-path">${file}</small>
              </header>
              <div class="docs-global-result-meta">Где: ${escapeHtml(whereLabel)} | Погрешность: ${escapeHtml(errorLabel)}</div>
              <p>${snippet}</p>
              <div class="docs-suggest-badges">${buildBadges(item)}</div>
              <button type="button" class="secondary docs-global-open" data-file="${file}">Открыть</button>
            </article>
          `;
        })
        .join("");

      resultsEl.insertAdjacentHTML("beforeend", html);
      resultsEl.querySelectorAll(".docs-global-open[data-file]").forEach((button) => {
        if (button.dataset.bound === "1") {
          return;
        }
        button.dataset.bound = "1";
        button.addEventListener("click", () => {
          const file = button.getAttribute("data-file");
          if (!file || typeof onOpenDoc !== "function") {
            return;
          }
          if (typeof onFeedback === "function") {
            onFeedback({ event: "search_open", query: state.query, file });
          }
          onOpenDoc(file, state.query);
        });
      });
    }

    async function runSearch({ reset }) {
      const query = (input.value || "").trim();
      state.query = query;
      if (query.length < 2 || typeof fetchSearch !== "function") {
        resultsEl.innerHTML = '<p class="docs-placeholder">Введите минимум 2 символа.</p>';
        suggestEl.innerHTML = "";
        relatedEl.innerHTML = "";
        state.hasMore = false;
        syncLazyState();
        return;
      }
      if (state.loading) {
        return;
      }

      state.loading = true;
      if (reset) {
        state.offset = 0;
      }
      try {
        const optionsPayload = currentSearchOptions();
        const [searchPayload, suggestPayload] = await Promise.all([
          fetchSearch(query, state.offset, state.limit, reset, optionsPayload),
          typeof fetchSuggestions === "function"
            ? fetchSuggestions(query, "global", 12, optionsPayload)
            : Promise.resolve({}),
        ]);

        const results = Array.isArray(searchPayload?.results) ? searchPayload.results : [];
        state.hasMore = Boolean(searchPayload?.has_more);
        appendResults(results, Boolean(reset));
        renderRelated(searchPayload?.related_queries || suggestPayload?.related_queries || []);
        renderSuggestions(suggestPayload?.suggestions || searchPayload?.suggestions || []);
        if (state.hasMore) {
          state.offset += state.limit;
        }
        syncLazyState();

        if (reset && typeof onFeedback === "function" && !state.trackedQueries.has(query.toLowerCase())) {
          state.trackedQueries.add(query.toLowerCase());
          onFeedback({ event: "search_submit", query });
        }
      } catch (error) {
        resultsEl.innerHTML = `<p style="color:red;">Ошибка поиска: ${escapeHtml(error?.message || "unknown")}</p>`;
        state.hasMore = false;
        syncLazyState();
      } finally {
        state.loading = false;
      }
    }

    const debouncedSearch = debounce(() => runSearch({ reset: true }), 220);
    input.addEventListener("input", debouncedSearch);
    input.addEventListener("keydown", (event) => {
      if (event.key === "Enter") {
        event.preventDefault();
        runSearch({ reset: true });
      }
    });
    btn?.addEventListener("click", () => runSearch({ reset: true }));
    moreBtn?.addEventListener("click", () => runSearch({ reset: false }));
    matchSelect?.addEventListener("change", () => {
      state.match = String(matchSelect.value || "all");
      runSearch({ reset: true });
    });
    strictToggle?.addEventListener("change", () => {
      state.strict = Boolean(strictToggle.checked);
      runSearch({ reset: true });
    });

    input.value = initialQuery;
    input.focus();
    runSearch({ reset: true });
  }

  async function fetchSuggestions(query, scope, limit, options = {}) {
    const params = new URLSearchParams();
    params.set("q", query || "");
    params.set("scope", scope || "local");
    params.set("limit", String(limit || 8));
    if (options?.match) {
      params.set("match", String(options.match));
    }
    if (typeof options?.strict !== "undefined") {
      params.set("strict", options.strict ? "1" : "0");
    }
    if (options?.section) {
      params.set("section", String(options.section));
    }
    return fetchJson(`/admin/api/docs/suggest?${params.toString()}`);
  }

  async function fetchSearch(query, offset, limit, track, options = {}) {
    const params = new URLSearchParams();
    params.set("q", query || "");
    params.set("offset", String(offset || 0));
    params.set("limit", String(limit || 10));
    params.set("track", track ? "1" : "0");
    if (options?.match) {
      params.set("match", String(options.match));
    }
    if (typeof options?.strict !== "undefined") {
      params.set("strict", options.strict ? "1" : "0");
    }
    if (options?.section) {
      params.set("section", String(options.section));
    }
    return fetchJson(`/admin/api/docs/search?${params.toString()}`);
  }

  async function sendFeedback(payload) {
    return fetchJson("/admin/api/docs/feedback", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(payload || {}),
    });
  }

  global.DocsSuggest = {
    debounce,
    createLocalSuggestController,
    openGlobalSearchPanel,
    fetchSuggestions,
    fetchSearch,
    sendFeedback,
  };
})(window);
