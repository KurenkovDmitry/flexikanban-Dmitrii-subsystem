function createOriginBadge(originLabel) {
  const badge = document.createElement('span');
  badge.className = 'badge badge--info key-origin-badge';
  badge.textContent = originLabel;
  return badge;
}

export function createKeysView() {
  const providerFilter = document.getElementById('keys-provider-filter');
  const statusFilter = document.getElementById('keys-status-filter');
  const searchInput = document.getElementById('keys-search');
  const table = document.getElementById('keys-table');
  const tableBody = table?.querySelector('tbody');
  const tableHeaders = table ? Array.from(table.querySelectorAll('th[data-sort]')) : [];
  const emptyNode = document.getElementById('keys-empty');
  const summaryNode = document.getElementById('keys-summary');
  const statusNode = document.getElementById('keys-status');
  const editor = document.getElementById('keys-editor');
  const jsonEditor = document.getElementById('keys-json-editor');
  const toggleJsonButton = document.getElementById('toggle-json-editor');
  const refreshButton = document.getElementById('refresh-keys');
  const saveButton = document.getElementById('save-keys');
  const lockedBanner = document.getElementById('keys-locked-banner');
  const unlockedBanner = document.getElementById('keys-unlocked-banner');
  const unlockTokenInput = document.getElementById('keys-unlock-token');
  const unlockButton = document.getElementById('keys-unlock-button');
  const lockButton = document.getElementById('keys-lock-button');
  const toolbar = document.querySelector('.keys-toolbar');
  const tableWrapper = document.querySelector('.keys-table-wrapper');

  const detailOverlay = document.getElementById('key-detail-overlay');
  const detailClose = document.getElementById('key-detail-overlay-close');
  const detailProvider = document.getElementById('key-detail-provider');
  const detailValue = document.getElementById('key-detail-value');
  const detailStatus = document.getElementById('key-detail-status');
  const detailFailures = document.getElementById('key-detail-failures');
  const detailCalls = document.getElementById('key-detail-calls');
  const detailCreated = document.getElementById('key-detail-created');
  const detailUpdated = document.getElementById('key-detail-updated');
  const detailOrigin = document.getElementById('key-detail-origin');
  const detailRevision = document.getElementById('key-detail-revision');

  if (!providerFilter || !statusFilter || !searchInput || !tableBody || !editor || !jsonEditor || !toggleJsonButton) {
    return null;
  }

  toggleJsonButton.setAttribute('aria-controls', 'keys-json-editor');

  function setStatus(message, variant = 'info') {
    if (!statusNode) {
      return;
    }
    statusNode.textContent = message || '';
    statusNode.classList.remove('status--error', 'status--message');
    if (!message) {
      return;
    }
    statusNode.classList.add(variant === 'error' ? 'status--error' : 'status--message');
  }

  function setSummary(message) {
    if (summaryNode) {
      summaryNode.textContent = message || '';
    }
  }

  function setLockedState(unlocked) {
    const visible = Boolean(unlocked);
    if (lockedBanner) {
      lockedBanner.hidden = visible;
    }
    if (unlockedBanner) {
      unlockedBanner.hidden = !visible;
    }
    [toolbar, tableWrapper, summaryNode, refreshButton, saveButton].forEach((node) => {
      if (node) {
        node.hidden = !visible;
      }
    });
    toggleJsonButton.hidden = !visible;
    if (!visible) {
      setJsonEditorVisibility(false);
      tableBody.innerHTML = '';
      if (emptyNode) {
        emptyNode.hidden = false;
        emptyNode.textContent = 'Введите токен для просмотра ключей.';
      }
      editor.value = '{}';
    }
  }

  function setJsonEditorVisibility(visible) {
    const enabled = Boolean(visible);
    jsonEditor.toggleAttribute('hidden', !enabled);
    jsonEditor.classList.toggle('keys-json--visible', enabled);
    toggleJsonButton.textContent = enabled ? 'Скрыть JSON' : 'Редактировать JSON';
    toggleJsonButton.setAttribute('aria-expanded', enabled ? 'true' : 'false');
    if (toolbar) {
      toolbar.classList.toggle('keys-toolbar--editor-open', enabled);
    }
    if (enabled) {
      requestAnimationFrame(() => {
        editor.focus();
        if (typeof jsonEditor.scrollIntoView === 'function') {
          jsonEditor.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }
      });
    }
  }

  function updateProviderOptions(providerNames, currentValue) {
    const fragment = document.createDocumentFragment();
    const allOption = document.createElement('option');
    allOption.value = 'all';
    allOption.textContent = 'Все провайдеры';
    fragment.appendChild(allOption);

    providerNames.forEach((name) => {
      const option = document.createElement('option');
      option.value = name;
      option.textContent = name;
      fragment.appendChild(option);
    });

    providerFilter.innerHTML = '';
    providerFilter.appendChild(fragment);
    providerFilter.value = providerNames.includes(currentValue) ? currentValue : 'all';
  }

  function renderRows(rows, options) {
    tableBody.innerHTML = '';

    if (!Array.isArray(rows) || rows.length === 0) {
      if (emptyNode) {
        emptyNode.hidden = false;
        emptyNode.textContent = options.emptyMessage;
      }
      return;
    }

    if (emptyNode) {
      emptyNode.hidden = true;
    }

    rows.forEach((row) => {
      const tr = document.createElement('tr');
      tr.dataset.provider = row.provider;
      tr.dataset.key = row.value;

      const providerCell = document.createElement('td');
      providerCell.textContent = row.provider;
      providerCell.dataset.label = options.labels.provider;
      tr.appendChild(providerCell);

      const keyCell = document.createElement('td');
      keyCell.textContent = row.value;
      keyCell.className = 'key-value';
      keyCell.dataset.label = options.labels.value;
      keyCell.title = options.tooltipBuilder(row);
      if (row.origin && row.origin !== 'store') {
        keyCell.append(' ');
        keyCell.appendChild(createOriginBadge(options.translateOrigin(row.origin)));
      }
      tr.appendChild(keyCell);

      const statusCell = document.createElement('td');
      statusCell.dataset.label = options.labels.status;
      const badge = document.createElement('span');
      badge.className = `badge badge--${row.status}`;
      badge.textContent = options.statusLabel(row.status);
      statusCell.appendChild(badge);
      tr.appendChild(statusCell);

      const callsCell = document.createElement('td');
      callsCell.dataset.label = options.labels.calls;
      callsCell.textContent = String(row.calls);
      tr.appendChild(callsCell);

      const failuresCell = document.createElement('td');
      failuresCell.dataset.label = options.labels.failures;
      failuresCell.textContent = String(row.failures);
      tr.appendChild(failuresCell);

      const actionsCell = document.createElement('td');
      actionsCell.className = 'keys-actions-cell';
      actionsCell.dataset.label = options.labels.actions;

      const actions = document.createElement('div');
      actions.className = 'keys-actions';

      if (row.status === 'disabled') {
        const enableBtn = document.createElement('button');
        enableBtn.type = 'button';
        enableBtn.className = 'key-action-enable';
        enableBtn.dataset.provider = row.provider;
        enableBtn.dataset.key = row.value;
        enableBtn.textContent = 'Включить';
        actions.appendChild(enableBtn);
      } else if (row.status === 'active') {
        const disableBtn = document.createElement('button');
        disableBtn.type = 'button';
        disableBtn.className = 'key-action-disable secondary';
        disableBtn.dataset.provider = row.provider;
        disableBtn.dataset.key = row.value;
        disableBtn.textContent = 'Выключить';
        actions.appendChild(disableBtn);
      }

      const detailBtn = document.createElement('button');
      detailBtn.type = 'button';
      detailBtn.className = 'key-action-details secondary';
      detailBtn.dataset.provider = row.provider;
      detailBtn.dataset.key = row.value;
      detailBtn.textContent = 'Подробнее';
      actions.appendChild(detailBtn);

      actionsCell.appendChild(actions);
      tr.appendChild(actionsCell);
      tableBody.appendChild(tr);
    });
  }

  function updateSortIndicators(sortField, sortDirection) {
    tableHeaders.forEach((header) => {
      const field = header.dataset.sort;
      header.classList.toggle('sorted-asc', field === sortField && sortDirection === 'asc');
      header.classList.toggle('sorted-desc', field === sortField && sortDirection === 'desc');
    });
  }

  function setEditorJson(raw) {
    const value = raw && Object.keys(raw).length ? raw : {};
    editor.value = JSON.stringify(value, null, 2);
  }

  function getEditorText() {
    return editor.value;
  }

  function setUnlockBusy(busy) {
    if (unlockButton) {
      unlockButton.disabled = busy;
    }
  }

  function setLockBusy(busy) {
    if (lockButton) {
      lockButton.disabled = busy;
    }
  }

  function getUnlockToken() {
    return unlockTokenInput?.value.trim() || '';
  }

  function clearUnlockToken() {
    if (unlockTokenInput) {
      unlockTokenInput.value = '';
    }
  }

  function clearDetail() {
    if (!detailProvider) {
      return;
    }
    detailProvider.textContent = '—';
    detailValue.textContent = '—';
    detailStatus.textContent = '—';
    detailFailures.textContent = '—';
    detailCalls.textContent = '—';
    detailCreated.textContent = '—';
    detailUpdated.textContent = '—';
    detailOrigin.textContent = '—';
    detailRevision.textContent = '';
  }

  function showDetail(data) {
    if (!detailOverlay || !detailProvider) {
      return;
    }
    detailProvider.textContent = data.provider || '—';
    detailValue.textContent = data.value || '—';
    detailStatus.textContent = data.status || '—';
    detailFailures.textContent = String(data.failures ?? '—');
    detailCalls.textContent = String(data.calls ?? '—');
    detailCreated.textContent = data.createdAt || '—';
    detailUpdated.textContent = data.updatedAt || '—';
    detailOrigin.textContent = data.origin || '—';
    detailRevision.textContent = data.revision || '';
    detailOverlay.hidden = false;
    detailOverlay.classList.add('swagger-overlay--open');
  }

  function closeDetail() {
    if (!detailOverlay) {
      return;
    }
    detailOverlay.classList.remove('swagger-overlay--open');
    detailOverlay.hidden = true;
    clearDetail();
  }

  return {
    setStatus,
    setSummary,
    setLockedState,
    setJsonEditorVisibility,
    updateProviderOptions,
    renderRows,
    updateSortIndicators,
    setEditorJson,
    getEditorText,
    setUnlockBusy,
    setLockBusy,
    getUnlockToken,
    clearUnlockToken,
    showDetail,
    closeDetail,
    isDetailOpen() {
      return Boolean(detailOverlay && !detailOverlay.hidden);
    },
    bindControls(handlers) {
      providerFilter.addEventListener('change', (event) => handlers.onProviderFilter(event.target.value));
      statusFilter.addEventListener('change', (event) => handlers.onStatusFilter(event.target.value));
      searchInput.addEventListener('input', (event) => handlers.onSearch(event.target.value));

      tableHeaders.forEach((header) => {
        header.addEventListener('click', () => {
          const field = header.dataset.sort;
          if (field) {
            handlers.onSort(field);
          }
        });
      });

      tableBody.addEventListener('click', (event) => {
        const enableBtn = event.target.closest('.key-action-enable');
        if (enableBtn) {
          handlers.onEnable(enableBtn.dataset.provider, enableBtn.dataset.key);
          return;
        }
        const disableBtn = event.target.closest('.key-action-disable');
        if (disableBtn) {
          handlers.onDisable(disableBtn.dataset.provider, disableBtn.dataset.key);
          return;
        }
        const detailBtn = event.target.closest('.key-action-details');
        if (detailBtn) {
          handlers.onDetails(detailBtn.dataset.provider, detailBtn.dataset.key);
        }
      });

      toggleJsonButton.addEventListener('click', handlers.onToggleJson);
      refreshButton?.addEventListener('click', handlers.onRefresh);
      saveButton?.addEventListener('click', handlers.onSave);
      unlockButton?.addEventListener('click', handlers.onUnlock);
      unlockTokenInput?.addEventListener('keydown', (event) => {
        if (event.key === 'Enter') {
          event.preventDefault();
          handlers.onUnlock();
        }
      });
      lockButton?.addEventListener('click', handlers.onLock);

      detailClose?.addEventListener('click', handlers.onCloseDetail);
      detailOverlay?.addEventListener('click', (event) => {
        if (event.target.dataset.overlayClose !== undefined) {
          handlers.onCloseDetail();
        }
      });
    },
  };
}
