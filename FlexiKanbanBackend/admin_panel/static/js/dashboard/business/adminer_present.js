import { fetchAdminerConnections, lockAdminer, unlockAdminer } from '../api/adminer_api.js';
import { createAdminerState } from '../types/adminer_types.js';
import { createAdminerView } from '../view/adminer_view.js';

export function initAdminerPresenter() {
  const view = createAdminerView();
  if (!view) {
    return null;
  }

  const state = createAdminerState();

  function closeInline(slug) {
    const wrapper = state.frames.get(slug);
    if (!wrapper) {
      return;
    }
    view.removeFrame(wrapper);
    state.frames.delete(slug);
  }

  function openInline(conn) {
    if (!conn || !conn.slug) {
      return;
    }
    if (state.frames.has(conn.slug)) {
      view.setStatus(`Подключение «${conn.name}» уже открыто`, 'message');
      return;
    }
    const wrapper = view.addFrame(conn, closeInline);
    if (wrapper) {
      state.frames.set(conn.slug, wrapper);
    }
  }

  function openTab(conn) {
    if (!conn) {
      return;
    }
    const target = conn.url || `/admin/adminer/${encodeURIComponent(conn.slug)}`;
    window.open(target, '_blank', 'noopener');
  }

  async function loadConnections() {
    view.setStatus('Загрузка подключений...', 'message');
    try {
      const payload = await fetchAdminerConnections();
      state.connections = Array.isArray(payload.connections) ? payload.connections : [];
      view.renderConnections(state.connections, { openInline, openTab });
      view.setStatus(`Доступно подключений: ${state.connections.length}`, 'muted');
    } catch (error) {
      state.connections = [];
      view.renderConnections([], { openInline, openTab });
      view.setStatus(error?.message || 'Не удалось получить список подключений', 'error');
    }
  }

  async function unlock() {
    const token = view.getToken();
    view.setUnlockBusy(true);
    view.setStatus(view.requiresToken ? 'Проверка токена...' : 'Подключение к Adminer...', 'message');
    try {
      await unlockAdminer(token);
      state.unlocked = true;
      view.clearToken();
      view.setUnlocked(true);
      view.setStatus('Adminer разблокирован', 'message');
      await loadConnections();
    } catch (error) {
      view.setStatus(error?.message || 'Токен не принят', 'error');
    } finally {
      view.setUnlockBusy(false);
    }
  }

  async function lock() {
    try {
      await lockAdminer();
    } catch (_) {
      // ignore
    }
    state.unlocked = false;
    Array.from(state.frames.keys()).forEach((slug) => closeInline(slug));

    if (!view.requiresToken) {
      await unlock();
      return;
    }

    view.setUnlocked(false);
    view.setStatus('Adminer заблокирован', 'muted');
  }

  view.bindUnlock(unlock);
  view.bindLock(lock);

  if (!view.requiresToken) {
    unlock();
  }

  return {
    lock,
  };
}
