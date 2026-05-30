// ======================================================
// DOCS HUB (PROD VERSION - MODAL & STANDALONE)
// ======================================================
function initDocsHub(options = {}) {
  const isStandalone = Boolean(options.standalone);
  const docsSuggest = window.DocsSuggest || null;

  const docsOverlay = document.getElementById("docs-overlay");
  const docsSidebar = document.getElementById("docs-sidebar");
  const docsView = document.getElementById("docs-view");
  const docsList = document.getElementById("docs-list");
  const searchInput = document.getElementById("docs-search-input");
  const globalSearchButton = document.getElementById("docs-global-search-button");
  const sidebarToggle = document.getElementById("docs-sidebar-toggle");
  const fullscreenToggle = document.getElementById("docs-fullscreen-toggle");
  const docsTocToggle = document.getElementById("docs-toc-toggle");
  const docsToc = document.getElementById("docs-toc");

  if (!docsList || !docsView) {
    return;
  }

  const state = {
    cache: {},
    index: [],
    fullscreen: false,
    currentFile: "",
    collapsedFolders: new Set(),
    globalSearchOpen: false,
  };

  function slugify(text) {
    return text
      .toString()
      .trim()
      .toLowerCase()
      .replace(/[^\p{L}\p{N}\s-]/gu, "")
      .replace(/\s+/g, "-")
      .replace(/-+/g, "-")
      .replace(/^-+|-+$/g, "");
  }

  function scrollToAnchor(anchor) {
    if (!anchor) {
      return;
    }
    const escaped =
      typeof CSS !== "undefined" && typeof CSS.escape === "function"
        ? CSS.escape(anchor)
        : anchor.replace(/"/g, '\\"');
    const target =
      docsView.querySelector(`#${escaped}`) ||
      docsView.querySelector(`[id="${anchor.replace(/"/g, '\\"')}"]`);
    if (!target) {
      return;
    }
    target.scrollIntoView({ behavior: "smooth" });
  }

  async function sendSearchFeedback(payload) {
    if (!docsSuggest || typeof docsSuggest.sendFeedback !== "function") {
      return;
    }
    try {
      await docsSuggest.sendFeedback(payload);
    } catch (_error) {
      // best effort tracking
    }
  }

  function ensureOverlayVisible() {
    if (isStandalone || !docsOverlay) {
      return;
    }
    if (!docsOverlay.hidden) {
      return;
    }
    docsOverlay.hidden = false;
    requestAnimationFrame(() => docsOverlay.classList.add("docs-overlay--open"));
    if (!state.index.length) {
      loadDocsList();
    }
  }

  function openDoc(file, anchor = "", options = {}) {
    if (!file) {
      return;
    }
    const query = String(options?.query || "").trim();
    const trackOpen = Boolean(options?.trackOpen);
    state.globalSearchOpen = false;
    loadDoc(file, anchor);
    if (trackOpen) {
      sendSearchFeedback({ event: "open_doc", file, query });
    }
  }

  // ======================================================
  // OPEN/CLOSE MODAL (ONLY IF NOT STANDALONE)
  // ======================================================
  if (!isStandalone && docsOverlay) {
    const docsButton = document.getElementById("docs-button");
    const docsClose = document.getElementById("docs-close");

    const openDocs = () => {
      ensureOverlayVisible();
    };

    const closeDocs = () => {
      docsOverlay.classList.remove("docs-overlay--open");
      setTimeout(() => {
        docsOverlay.hidden = true;
      }, 250);
    };

    docsButton?.addEventListener("click", openDocs);
    docsClose?.addEventListener("click", closeDocs);
    docsOverlay.addEventListener("click", (event) => {
      if (event.target.dataset.overlayClose !== undefined) {
        closeDocs();
      }
    });
  } else {
    // STANDALONE /docs -> load immediately
    loadDocsList();
  }

  // ======================================================
  // SIDEBAR TOGGLE (Slide-Push)
  // ======================================================
  sidebarToggle?.addEventListener("click", () => {
    sidebarToggle.classList.toggle("active");
    docsSidebar?.classList.toggle("hidden");
  });

  // ======================================================
  // FULLSCREEN MODE
  // ======================================================
  fullscreenToggle?.addEventListener("click", () => {
    state.fullscreen = !state.fullscreen;
    const dialog = isStandalone
      ? document.querySelector("#docs-root")
      : document.querySelector(".docs-overlay__dialog");
    dialog?.classList.toggle("fullscreen", state.fullscreen);
    if (fullscreenToggle) {
      fullscreenToggle.textContent = state.fullscreen ? "⤢" : "⛶";
    }
  });

  // ======================================================
  // TABLE OF CONTENTS TOGGLE
  // ======================================================
  docsTocToggle?.addEventListener("click", () => {
    if (!docsToc) {
      return;
    }
    const hidden = docsToc.hasAttribute("hidden");
    if (hidden) {
      docsToc.removeAttribute("hidden");
      docsTocToggle.textContent = "▼ Оглавление";
    } else {
      docsToc.setAttribute("hidden", "");
      docsTocToggle.textContent = "▶ Оглавление";
    }
  });

  // ======================================================
  // LOCAL FILE SEARCH
  // ======================================================
  searchInput?.addEventListener("input", (event) => {
    renderDocsList(event.target.value || "");
  });

  if (
    searchInput &&
    docsSuggest &&
    typeof docsSuggest.createLocalSuggestController === "function" &&
    typeof docsSuggest.fetchSuggestions === "function"
  ) {
    docsSuggest.createLocalSuggestController({
      inputEl: searchInput,
      fetchSuggestions: (query, scope, limit) =>
        docsSuggest.fetchSuggestions(query, scope, limit, {
          match: "names",
          strict: false,
        }),
      onPick: (item, query) => {
        if (!item?.file) {
          return;
        }
        openDoc(item.file, "", { trackOpen: true, query });
      },
      onFeedback: (payload) => {
        sendSearchFeedback(payload);
      },
    });
  }

  globalSearchButton?.addEventListener("click", () => {
    ensureOverlayVisible();
    openGlobalSearchPanel(searchInput?.value || "");
  });

  // ======================================================
  // GLOBAL KEYBOARD SHORTCUTS
  // ======================================================
  document.addEventListener("keydown", (event) => {
    if (event.ctrlKey && event.key.toLowerCase() === "k") {
      event.preventDefault();
      ensureOverlayVisible();
      openGlobalSearchPanel(searchInput?.value || "");
      return;
    }

    if (event.key === "Escape" && !isStandalone && docsOverlay && !docsOverlay.hidden) {
      docsOverlay.classList.remove("docs-overlay--open");
      setTimeout(() => {
        docsOverlay.hidden = true;
      }, 200);
      return;
    }

    if (event.key === "Escape" && state.globalSearchOpen) {
      state.globalSearchOpen = false;
      if (state.currentFile) {
        loadDoc(state.currentFile);
      } else {
        docsView.innerHTML = '<p class="docs-placeholder">Выберите документ слева...</p>';
      }
    }
  });

  // ======================================================
  // LOAD DOCS LIST
  // ======================================================
  async function loadDocsList() {
    try {
      const res = await fetch("/admin/api/docs/list");
      const data = await res.json();
      state.index = Array.isArray(data.docs) ? data.docs : [];
      renderDocsList(searchInput?.value || "");
      if (!state.currentFile && state.index.length > 0) {
        loadDoc(state.index[0].file);
      }
    } catch (error) {
      console.error("Ошибка загрузки списка docs:", error);
    }
  }

  function createFolderNode(name, path) {
    return {
      name,
      path,
      folders: new Map(),
      files: [],
    };
  }

  function buildFolderTree(docs) {
    const root = createFolderNode("", "");
    docs.forEach((doc) => {
      const filePath = String(doc.file || "").trim().replace(/\\/g, "/");
      if (!filePath) {
        return;
      }

      const parts = filePath.split("/").filter(Boolean);
      if (!parts.length) {
        return;
      }

      let current = root;
      let folderPath = "";
      parts.slice(0, -1).forEach((part) => {
        folderPath = folderPath ? `${folderPath}/${part}` : part;
        if (!current.folders.has(part)) {
          current.folders.set(part, createFolderNode(part, folderPath));
        }
        current = current.folders.get(part);
      });

      current.files.push(doc);
    });
    return root;
  }

  function sortedFolders(node) {
    return Array.from(node.folders.values()).sort((a, b) =>
      a.name.localeCompare(b.name, "ru", { sensitivity: "base" })
    );
  }

  function sortedFiles(node) {
    return [...node.files].sort((a, b) => {
      const aName = String(a.title || a.file || "").toLowerCase();
      const bName = String(b.title || b.file || "").toLowerCase();
      return aName.localeCompare(bName, "ru", { sensitivity: "base" });
    });
  }

  function appendTreeChildren(container, node, depth, forceExpanded) {
    sortedFolders(node).forEach((folder) => {
      const folderItem = buildFolderItem(folder, depth, forceExpanded);
      if (folderItem) {
        container.appendChild(folderItem);
      }
    });

    sortedFiles(node).forEach((doc) => {
      container.appendChild(buildDocItem(doc, depth));
    });
  }

  function buildFolderItem(folder, depth, forceExpanded) {
    const childrenNode = document.createElement("ul");
    childrenNode.className = "docs-folder-children";
    appendTreeChildren(childrenNode, folder, depth + 1, forceExpanded);
    if (!childrenNode.children.length) {
      return null;
    }

    const folderNode = document.createElement("li");
    folderNode.className = "docs-folder-node";
    folderNode.dataset.folder = folder.path || "";

    const folderHeader = document.createElement("button");
    folderHeader.type = "button";
    folderHeader.className = "docs-folder-header";
    folderHeader.textContent = folder.name || "root";
    folderHeader.style.setProperty("--docs-depth", String(depth));

    const collapsed = !forceExpanded && state.collapsedFolders.has(folder.path);
    if (collapsed) {
      childrenNode.classList.add("collapsed");
      folderHeader.classList.add("collapsed");
    }

    folderHeader.addEventListener("click", () => {
      if (forceExpanded) {
        return;
      }
      const isCollapsed = childrenNode.classList.toggle("collapsed");
      folderHeader.classList.toggle("collapsed", isCollapsed);
      if (isCollapsed) {
        state.collapsedFolders.add(folder.path);
      } else {
        state.collapsedFolders.delete(folder.path);
      }
    });

    folderNode.append(folderHeader, childrenNode);
    return folderNode;
  }

  function buildDocItem(doc, depth) {
    const item = document.createElement("li");
    item.className = "docs-doc-item";
    item.style.setProperty("--docs-depth", String(depth));

    const title = document.createElement("span");
    title.className = "docs-file-title";
    title.textContent = doc.title || doc.file || "Документ";

    const path = document.createElement("small");
    path.className = "docs-file-path";
    path.textContent = doc.file || "";

    item.append(title, path);
    item.dataset.file = doc.file || "";
    item.addEventListener("click", () => openDoc(doc.file, "", { trackOpen: true }));
    if (doc.file === state.currentFile) {
      item.classList.add("active");
    }
    return item;
  }

  function markActiveDoc(file) {
    docsList.querySelectorAll(".docs-doc-item").forEach((item) => {
      const isActive = item.dataset.file === file;
      item.classList.toggle("active", isActive);
      if (!isActive) {
        return;
      }

      let folderNode = item.parentElement?.closest(".docs-folder-node");
      while (folderNode) {
        const children = folderNode.querySelector(":scope > .docs-folder-children");
        if (children) {
          children.classList.remove("collapsed");
        }
        const header = folderNode.querySelector(":scope > .docs-folder-header");
        header?.classList.remove("collapsed");
        const folderPath = folderNode.dataset.folder || "";
        if (folderPath) {
          state.collapsedFolders.delete(folderPath);
        }
        folderNode = folderNode.parentElement?.closest(".docs-folder-node");
      }
    });
  }

  function renderDocsList(filter = "") {
    const needle = filter.trim().toLowerCase();
    docsList.innerHTML = "";

    const filteredDocs = state.index.filter((doc) => {
      const title = String(doc.title || "").toLowerCase();
      const file = String(doc.file || "").toLowerCase();
      const section = String(doc.section || "").toLowerCase();
      return !needle || title.includes(needle) || file.includes(needle) || section.includes(needle);
    });

    if (!filteredDocs.length) {
      const empty = document.createElement("li");
      empty.className = "docs-empty";
      empty.textContent = "Ничего не найдено";
      docsList.appendChild(empty);
      return;
    }

    const tree = buildFolderTree(filteredDocs);
    appendTreeChildren(docsList, tree, 0, Boolean(needle));

    if (state.currentFile) {
      markActiveDoc(state.currentFile);
    }
  }

  // ======================================================
  // LOAD DOC CONTENT
  // ======================================================
  async function loadDoc(file, anchor = "") {
    if (!file) {
      return;
    }
    state.globalSearchOpen = false;
    state.currentFile = file;
    markActiveDoc(file);

    const afterRender = () => {
      enhanceDocLinks();
      buildTOC();
      if (!anchor) {
        docsView.scrollTo({ top: 0, behavior: "auto" });
        return;
      }
      try {
        scrollToAnchor(decodeURIComponent(anchor));
      } catch (_error) {
        scrollToAnchor(anchor);
      }
    };

    if (state.cache[file]) {
      docsView.innerHTML = state.cache[file];
      afterRender();
      return;
    }

    try {
      const res = await fetch(`/admin/api/docs/view?file=${encodeURIComponent(file)}`);
      const data = await res.json();
      if (data.html) {
        state.cache[file] = data.html;
        docsView.innerHTML = data.html;
        afterRender();
      } else {
        docsView.innerHTML = `<p class="docs-message docs-message--error">Ошибка: ${data.error || "неизвестно"}</p>`;
      }
    } catch (_error) {
      docsView.innerHTML = '<p class="docs-message docs-message--error">Ошибка загрузки документа.</p>';
    }
  }

  function enhanceDocLinks() {
    const links = docsView.querySelectorAll("a[data-doc]");
    links.forEach((link) => {
      const file = link.getAttribute("data-doc");
      const anchor = link.getAttribute("data-anchor") || "";
      link.addEventListener("click", (event) => {
        event.preventDefault();
        if (file) {
          openDoc(file, anchor);
        }
      });
    });

    const anchorLinks = docsView.querySelectorAll('a[href^="#"]');
    anchorLinks.forEach((link) => {
      const rawHref = link.getAttribute("href") || "";
      const anchor = rawHref.replace(/^#/, "");
      link.addEventListener("click", (event) => {
        event.preventDefault();
        if (!anchor) {
          docsView.scrollTo({ top: 0, behavior: "smooth" });
          return;
        }
        try {
          scrollToAnchor(decodeURIComponent(anchor));
        } catch (_error) {
          scrollToAnchor(anchor);
        }
      });
    });
  }

  function buildTOC() {
    if (!docsToc || !docsTocToggle) {
      return;
    }
    docsToc.innerHTML = "";
    const headings = docsView.querySelectorAll("h1, h2, h3");
    if (!headings.length) {
      docsToc.setAttribute("hidden", "");
      docsTocToggle.style.display = "none";
      return;
    }

    docsTocToggle.style.display = "block";
    docsToc.removeAttribute("hidden");
    const usedIds = new Set();
    headings.forEach((heading) => {
      if (heading.id) {
        usedIds.add(heading.id);
        return;
      }
      const base = slugify(heading.textContent || "");
      let candidate = base || "section";
      let suffix = 2;
      while (usedIds.has(candidate)) {
        candidate = `${base || "section"}-${suffix}`;
        suffix += 1;
      }
      heading.id = candidate;
      usedIds.add(candidate);
    });

    headings.forEach((heading) => {
      const item = document.createElement("li");
      item.textContent = heading.textContent?.trim() || "Без названия";
      if (heading.tagName === "H2") {
        item.style.paddingLeft = "12px";
      } else if (heading.tagName === "H3") {
        item.style.paddingLeft = "24px";
      }
      item.addEventListener("click", () => scrollToAnchor(heading.id));
      docsToc.appendChild(item);
    });
  }

  // ======================================================
  // GLOBAL SEARCH
  // ======================================================
  function openGlobalSearchPanel(initialQuery = "") {
    if (
      docsSuggest &&
      typeof docsSuggest.openGlobalSearchPanel === "function" &&
      typeof docsSuggest.fetchSearch === "function" &&
      typeof docsSuggest.fetchSuggestions === "function"
    ) {
      state.globalSearchOpen = true;
      docsView.innerHTML = '<div class="docs-global-search-host"></div>';
      const hostEl = docsView.querySelector(".docs-global-search-host");
      if (!hostEl) {
        return;
      }

      docsSuggest.openGlobalSearchPanel({
        hostEl,
        initialQuery: (initialQuery || "").trim(),
        fetchSearch: (query, offset, limit, track, searchOptions) =>
          docsSuggest.fetchSearch(query, offset, limit, track, searchOptions),
        fetchSuggestions: (query, scope, limit, suggestOptions) =>
          docsSuggest.fetchSuggestions(query, scope, limit, suggestOptions),
        onFeedback: (payload) => {
          sendSearchFeedback(payload);
        },
        onOpenDoc: (file, query) => {
          if (!file) {
            return;
          }
          openDoc(file, "", { trackOpen: true, query });
        },
      });
      return;
    }

    const fallbackQuery = (initialQuery || "").trim() || prompt("Поиск по содержанию документации:");
    if (fallbackQuery) {
      globalSearchFallback(fallbackQuery);
    }
  }

  async function globalSearchFallback(query) {
    try {
      state.globalSearchOpen = true;
      const res = await fetch(
        `/admin/api/docs/search?q=${encodeURIComponent(query)}&track=1&match=all&strict=0`
      );
      const data = await res.json();
      if (!Array.isArray(data.results) || data.results.length === 0) {
        docsView.innerHTML = `<p class="docs-message docs-message--muted">Ничего не найдено по "${query}"</p>`;
        return;
      }
      docsView.innerHTML =
        "<h3>Результаты поиска:</h3>" +
        data.results
          .map((result) => {
            const safeTitle = result.title || result.file || "Документ";
            const safeFile = result.file || "";
            const safeSnippet = result.snippet || "";
            return `
              <div class="search-result" data-file="${safeFile}">
                <strong>${safeTitle}</strong>
                <small class="docs-file-path">${safeFile}</small>
                <pre class="text-ellipsis">${safeSnippet}</pre>
              </div>
            `;
          })
          .join("<hr>");

      docsView.querySelectorAll(".search-result[data-file]").forEach((item) => {
        const file = item.getAttribute("data-file");
        item.addEventListener("click", () => {
          if (!file) {
            return;
          }
          sendSearchFeedback({ event: "search_open", file, query });
          openDoc(file, "", { trackOpen: true, query });
        });
      });
    } catch (_error) {
      docsView.innerHTML = "<p style=\"color:red;\">Ошибка поиска</p>";
    }
  }
}

window.initDocsHub = initDocsHub;
