function appendTimestamp(url) {
  if (!url) {
    return '';
  }
  const parts = url.split('#');
  const base = parts[0];
  const hash = parts.length > 1 ? `#${parts.slice(1).join('#')}` : '';
  const separator = base.includes('?') ? '&' : '?';
  return `${base}${separator}ts=${Date.now()}${hash}`;
}

export function createAdminerView() {
  const panel = document.querySelector('.panel--adminer');
  if (!panel) {
    return null;
  }

  const tokenInput = document.getElementById('adminer-token');
  const unlockButton = document.getElementById('adminer-unlock');
  const lockButton = document.getElementById('adminer-lock');
  const lockedBanner = document.getElementById('adminer-locked');
  const unlockedBanner = document.getElementById('adminer-unlocked');
  const connectionsBlock = document.getElementById('adminer-connections');
  const connectionsList = document.getElementById('adminer-connections-list');
  const statusNode = document.getElementById('adminer-status');
  const grid = document.getElementById('adminer-grid');

  const requiresToken = panel.dataset.requiresToken !== 'false';

  function setStatus(message, variant = 'muted') {
    if (!statusNode) {
      return;
    }
    statusNode.textContent = message || '';
    statusNode.classList.remove('status--muted', 'status--message', 'status--error');
    if (!message) {
      statusNode.classList.add('status--muted');
      return;
    }
    if (variant === 'error') {
      statusNode.classList.add('status--error');
      return;
    }
    if (variant === 'message') {
      statusNode.classList.add('status--message');
      return;
    }
    statusNode.classList.add('status--muted');
  }

  function setUnlocked(unlocked) {
    if (lockedBanner) {
      lockedBanner.hidden = unlocked || !requiresToken;
    }
    if (unlockedBanner) {
      unlockedBanner.hidden = !unlocked;
    }
    if (connectionsBlock) {
      connectionsBlock.hidden = !unlocked;
    }
  }

  function renderConnections(connections, handlers) {
    if (!connectionsList) {
      return;
    }

    connectionsList.innerHTML = '';
    if (!Array.isArray(connections) || connections.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'status status--muted';
      empty.textContent = 'Подключения не настроены.';
      connectionsList.appendChild(empty);
      return;
    }

    connections.forEach((conn) => {
      const card = document.createElement('article');
      card.className = 'adminer-connection';

      const header = document.createElement('header');
      header.className = 'adminer-connection__header';
      const title = document.createElement('h4');
      title.textContent = conn.name;
      header.appendChild(title);
      card.appendChild(header);

      const metaList = document.createElement('dl');
      metaList.className = 'adminer-connection__meta';
      [
        ['Сервер', conn.server],
        ['База', conn.database],
        ['Пользователь', conn.username],
        ['Драйвер', conn.driver],
      ].forEach(([label, value]) => {
        const dt = document.createElement('dt');
        dt.textContent = label;
        const dd = document.createElement('dd');
        dd.textContent = value || '—';
        metaList.append(dt, dd);
      });
      card.appendChild(metaList);

      const actions = document.createElement('div');
      actions.className = 'adminer-connection__actions';

      const openInline = document.createElement('button');
      openInline.type = 'button';
      openInline.textContent = 'Открыть в панели';
      openInline.addEventListener('click', () => handlers.openInline(conn));

      const openTab = document.createElement('button');
      openTab.type = 'button';
      openTab.classList.add('secondary');
      openTab.textContent = 'Открыть в новой вкладке';
      openTab.addEventListener('click', () => handlers.openTab(conn));

      actions.append(openInline, openTab);
      card.appendChild(actions);
      connectionsList.appendChild(card);
    });
  }

  function addFrame(conn, onClose) {
    if (!grid) {
      const target = conn.url || `/admin/adminer/${encodeURIComponent(conn.slug)}`;
      window.open(target, '_blank', 'noopener');
      return null;
    }

    const wrapper = document.createElement('div');
    wrapper.className = 'adminer-frame';

    const toolbar = document.createElement('div');
    toolbar.className = 'adminer-frame__toolbar';

    const title = document.createElement('h4');
    title.textContent = conn.name;

    const closeBtn = document.createElement('button');
    closeBtn.type = 'button';
    closeBtn.className = 'adminer-frame__close';
    closeBtn.textContent = '×';
    closeBtn.addEventListener('click', () => onClose(conn.slug));

    toolbar.append(title, closeBtn);

    const iframe = document.createElement('iframe');
    const target = conn.url || `/admin/adminer/${encodeURIComponent(conn.slug)}`;
    iframe.src = appendTimestamp(target);
    iframe.loading = 'lazy';

    wrapper.append(toolbar, iframe);
    grid.appendChild(wrapper);
    grid.hidden = false;
    return wrapper;
  }

  function removeFrame(wrapper) {
    if (wrapper && wrapper.parentElement) {
      wrapper.parentElement.removeChild(wrapper);
    }
    if (grid && grid.childElementCount === 0) {
      grid.hidden = true;
    }
  }

  return {
    requiresToken,
    getToken() {
      return tokenInput?.value.trim() || '';
    },
    clearToken() {
      if (tokenInput) {
        tokenInput.value = '';
      }
    },
    setUnlockBusy(busy) {
      if (unlockButton) {
        unlockButton.disabled = busy;
      }
    },
    setStatus,
    setUnlocked,
    renderConnections,
    addFrame,
    removeFrame,
    bindUnlock(handler) {
      unlockButton?.addEventListener('click', handler);
      tokenInput?.addEventListener('keydown', (event) => {
        if (event.key === 'Enter') {
          event.preventDefault();
          handler();
        }
      });
    },
    bindLock(handler) {
      lockButton?.addEventListener('click', handler);
    },
  };
}
