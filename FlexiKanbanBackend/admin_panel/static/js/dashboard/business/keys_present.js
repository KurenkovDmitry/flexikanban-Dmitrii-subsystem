import {
  disableKey,
  enableKey,
  fetchKeyDetails,
  fetchKeys,
  lockKeys,
  saveKeys,
  unlockKeys,
} from '../api/keys_api.js';
import {
  createKeyState,
  KEY_STATUS_LABELS,
  KEY_STATUS_ORDER,
  KEY_TABLE_LABELS,
  normaliseProviders,
} from '../types/keys_types.js';
import { createKeysView } from '../view/keys_view.js';

function formatDateTime(value) {
  if (!value) {
    return '—';
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return String(value);
  }
  return date.toLocaleString();
}

function translateOrigin(origin) {
  if (!origin) {
    return 'store';
  }
  if (origin === 'db') {
    return 'БД';
  }
  if (origin === 'env') {
    return 'ENV';
  }
  if (origin === 'pool') {
    return 'пул';
  }
  return origin;
}

export function initKeysPresenter() {
  const view = createKeysView();
  if (!view) {
    return null;
  }

  const state = createKeyState();
  let jsonVisible = false;

  function renderOptions(emptyMessage) {
    return {
      emptyMessage,
      labels: KEY_TABLE_LABELS,
      statusLabel: (status) => KEY_STATUS_LABELS[status] || status,
      translateOrigin,
      tooltipBuilder: (row) => {
        const parts = [row.value];
        if (row.created_at) {
          parts.push(`Создан: ${formatDateTime(row.created_at)}`);
        }
        if (row.updated_at) {
          parts.push(`Обновлён: ${formatDateTime(row.updated_at)}`);
        }
        return parts.join('\n');
      },
    };
  }

  function setState(payload) {
    state.unlocked = Boolean(payload?.unlocked);
    state.providers = normaliseProviders(payload?.providers);
    state.raw = payload?.raw || {};
    state.store = payload?.store || null;

    view.setLockedState(state.unlocked);
    view.setEditorJson(state.raw);

    const providerNames = state.providers.map((provider) => provider.name);
    if (!providerNames.includes(state.filterProvider)) {
      state.filterProvider = 'all';
    }
    view.updateProviderOptions(providerNames, state.filterProvider);

    if (!state.unlocked) {
      jsonVisible = false;
      view.setJsonEditorVisibility(false);
    }

    renderTable();
    renderSummary();
  }

  function collectRows() {
    if (!state.unlocked) {
      return [];
    }

    const rows = [];
    state.providers.forEach((provider) => {
      provider.keys.forEach((key) => {
        const failures = Number(key.failures);
        const calls = Number(key.calls);
        rows.push({
          provider: provider.name,
          value: key.value,
          status: key.status || 'unknown',
          failures: Number.isFinite(failures) ? failures : 0,
          calls: Number.isFinite(calls) ? calls : 0,
          origin: key.origin || 'store',
          created_at: key.created_at || null,
          updated_at: key.updated_at || null,
        });
      });
    });

    return rows;
  }

  function applyFilters(rows) {
    return rows.filter((row) => {
      if (state.filterProvider !== 'all' && row.provider !== state.filterProvider) {
        return false;
      }
      if (state.filterStatus !== 'all' && row.status !== state.filterStatus) {
        return false;
      }
      if (state.search) {
        return row.value.toLowerCase().includes(state.search);
      }
      return true;
    });
  }

  function sortRows(rows) {
    const direction = state.sortDirection === 'asc' ? 1 : -1;
    const field = state.sortField;

    return rows.sort((left, right) => {
      if (field === 'failures') {
        return (left.failures - right.failures) * direction;
      }
      if (field === 'calls') {
        return (left.calls - right.calls) * direction;
      }
      if (field === 'status') {
        const diff = (KEY_STATUS_ORDER[left.status] ?? 99) - (KEY_STATUS_ORDER[right.status] ?? 99);
        if (diff !== 0) {
          return diff * direction;
        }
        return left.value.localeCompare(right.value) * direction;
      }
      if (field === 'value') {
        const diff = left.value.localeCompare(right.value);
        if (diff !== 0) {
          return diff * direction;
        }
        return left.provider.localeCompare(right.provider) * direction;
      }
      const diff = left.provider.localeCompare(right.provider);
      if (diff !== 0) {
        return diff * direction;
      }
      return left.value.localeCompare(right.value) * direction;
    });
  }

  function renderTable() {
    if (!state.unlocked) {
      view.renderRows([], renderOptions('Введите токен для просмотра ключей.'));
      view.updateSortIndicators(state.sortField, state.sortDirection);
      return;
    }

    const rows = sortRows(applyFilters(collectRows()));
    const emptyMessage = state.providers.length
      ? 'Нет ключей под выбранные фильтры.'
      : 'Ключи отсутствуют.';
    view.renderRows(rows, renderOptions(emptyMessage));
    view.updateSortIndicators(state.sortField, state.sortDirection);
  }

  function renderSummary() {
    if (!state.unlocked) {
      view.setSummary('Доступ к ключам заблокирован.');
      return;
    }
    if (!state.providers.length) {
      view.setSummary('Ключи не найдены.');
      return;
    }

    const parts = state.providers.map((provider) => {
      if (provider.error) {
        return `${provider.name}: ошибка статуса (${provider.error})`;
      }

      const details = [];
      const stats = provider.stats;
      if (stats.disabled) {
        details.push(`выключено ${stats.disabled}`);
      }
      if (stats.missing) {
        details.push(`нет в пуле ${stats.missing}`);
      }
      if (stats.unknown) {
        details.push(`неизвестно ${stats.unknown}`);
      }
      if (stats.external) {
        details.push(`в пуле ${stats.external}`);
      }
      if (provider.totalRequests) {
        details.push(`запросов ${provider.totalRequests}`);
      }

      const suffix = details.length ? `, ${details.join(', ')}` : '';
      return `${provider.name}: активных ${stats.active}/${stats.total}${suffix}`;
    });

    if (state.store) {
      const details = [];
      if (state.store.updated_at) {
        details.push(`обновлено ${formatDateTime(state.store.updated_at)}`);
      }
      if (state.store.revision !== undefined) {
        details.push(`ревизия ${state.store.revision}`);
      }
      if (details.length) {
        parts.push(`Хранилище: ${details.join(', ')}`);
      }
    }

    view.setSummary(parts.join(' • '));
  }

  async function load(options = {}) {
    const silent = Boolean(options.silent);
    if (!silent) {
      view.setStatus('Загрузка...');
    }

    try {
      const payload = await fetchKeys();
      if (payload?.locked) {
        setState({ providers: [], raw: {}, store: null, unlocked: false });
        view.setStatus('Просмотр ключей заблокирован');
        return;
      }
      setState(payload);
      view.setStatus(silent ? '' : 'Загружено');
    } catch (error) {
      setState({ providers: [], raw: {}, store: null, unlocked: state.unlocked });
      view.setStatus(error?.message || 'Ошибка загрузки', 'error');
    }
  }

  async function onUnlock() {
    const token = view.getUnlockToken();
    if (!token) {
      view.setStatus('Введите токен для просмотра ключей', 'error');
      return;
    }

    view.setUnlockBusy(true);
    view.setStatus('Проверка токена...');
    try {
      await unlockKeys(token);
      view.clearUnlockToken();
      await load({ silent: true });
      view.setStatus('Доступ к ключам открыт');
    } catch (error) {
      view.setStatus(error?.message || 'Ошибка разблокировки', 'error');
    } finally {
      view.setUnlockBusy(false);
    }
  }

  async function onLock() {
    view.setLockBusy(true);
    try {
      await lockKeys();
    } catch (_) {
      // ignore
    } finally {
      view.setLockBusy(false);
    }
    setState({ providers: [], raw: {}, store: null, unlocked: false });
    view.setStatus('Доступ к ключам закрыт');
  }

  async function onSave() {
    view.setStatus('Сохранение...');
    try {
      const parsed = JSON.parse(view.getEditorText());
      const payload = await saveKeys(parsed);
      setState(payload);
      view.setStatus('Сохранено');
    } catch (error) {
      view.setStatus(error?.message || 'Ошибка сохранения', 'error');
    }
  }

  async function onEnable(provider, key) {
    view.setStatus('Включение ключа...');
    try {
      const payload = await enableKey(provider, key);
      setState(payload);
      view.setStatus('Ключ восстановлен');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось включить ключ', 'error');
    }
  }

  async function onDisable(provider, key) {
    view.setStatus('Выключение ключа...');
    try {
      const payload = await disableKey(provider, key);
      setState(payload);
      view.setStatus('Ключ выключен');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось выключить ключ', 'error');
    }
  }

  async function onDetails(provider, key) {
    view.setStatus('Загрузка деталей...');
    try {
      const payload = await fetchKeyDetails(provider, key);
      const record = payload.record || {};
      const status = payload.status || {};
      const store = payload.store || {};

      let statusKey = 'unknown';
      if (status.disabled) {
        statusKey = 'disabled';
      } else if (status.active) {
        statusKey = 'active';
      }

      const revisions = [];
      if (store.revision !== undefined) {
        revisions.push(`ревизия ${store.revision}`);
      }
      if (store.updated_at) {
        revisions.push(`обновлено ${formatDateTime(store.updated_at)}`);
      }

      view.showDetail({
        provider: record.provider || provider,
        value: record.value || key,
        status: KEY_STATUS_LABELS[statusKey] || statusKey,
        failures: Number.isFinite(Number(status.failures)) ? Number(status.failures) : 0,
        calls: Number.isFinite(Number(status.calls)) ? Number(status.calls) : 0,
        createdAt: formatDateTime(record.created_at),
        updatedAt: formatDateTime(record.updated_at),
        origin: translateOrigin(record.origin || 'store'),
        revision: revisions.length ? `Хранилище: ${revisions.join(', ')}` : '',
      });
      view.setStatus('');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось получить детали ключа', 'error');
    }
  }

  function onCloseDetail() {
    view.closeDetail();
  }

  function onToggleJson() {
    jsonVisible = !jsonVisible;
    view.setJsonEditorVisibility(jsonVisible);
  }

  view.bindControls({
    onProviderFilter(value) {
      state.filterProvider = value;
      renderTable();
    },
    onStatusFilter(value) {
      state.filterStatus = value;
      renderTable();
    },
    onSearch(value) {
      state.search = value.trim().toLowerCase();
      renderTable();
    },
    onSort(field) {
      if (state.sortField === field) {
        state.sortDirection = state.sortDirection === 'asc' ? 'desc' : 'asc';
      } else {
        state.sortField = field;
        state.sortDirection = 'asc';
      }
      renderTable();
    },
    onEnable,
    onDisable,
    onDetails,
    onToggleJson,
    onRefresh: () => load(),
    onSave,
    onUnlock,
    onLock,
    onCloseDetail,
  });

  view.setLockedState(false);
  view.setJsonEditorVisibility(false);
  load();

  return {
    closeDetail: onCloseDetail,
    isDetailOpen() {
      return view.isDetailOpen();
    },
  };
}
