import { fetchAdminRoles, grantAdminRole, revokeAdminRole } from '../api/owner_admin_api.js';
import { createOwnerAdminView } from '../view/owner_admin_view.js';

function isValidEmail(value) {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value);
}

export function initOwnerAdminPresenter() {
  const view = createOwnerAdminView();
  if (!view) {
    return null;
  }

  async function loadAdmins() {
    view.setStatus('Загрузка списка admin...', 'message');
    try {
      const payload = await fetchAdminRoles();
      const admins = Array.isArray(payload?.admins) ? payload.admins : [];
      admins.sort((left, right) => {
        const leftEmail = String(left?.email || '').toLowerCase();
        const rightEmail = String(right?.email || '').toLowerCase();
        return leftEmail.localeCompare(rightEmail);
      });
      view.renderAdmins(admins, { revoke: revoke });
      view.setStatus(`Найдено admin-аккаунтов: ${admins.length}`, 'muted');
    } catch (error) {
      view.renderAdmins([], { revoke });
      view.setStatus(error?.message || 'Не удалось загрузить список admin', 'error');
    }
  }

  async function submit() {
    const email = view.getEmail();
    if (!isValidEmail(email)) {
      view.setStatus('Введите корректный email', 'error');
      return;
    }

    view.setStatus('Выдача роли admin...', 'message');
    try {
      const result = await grantAdminRole(email);
      view.setOutput(JSON.stringify(result, null, 2));
      await loadAdmins();
      view.setStatus('Роль admin обработана успешно', 'message');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось выдать роль admin', 'error');
    }
  }

  async function revoke(email) {
    if (!isValidEmail(email)) {
      view.setStatus('Некорректный email для отзыва роли', 'error');
      return;
    }
    const answer = window.confirm(`Забрать роль admin у ${email}?`);
    if (!answer) {
      return;
    }

    view.setStatus('Отзыв роли admin...', 'message');
    try {
      const result = await revokeAdminRole(email);
      view.setOutput(JSON.stringify(result, null, 2));
      await loadAdmins();
      view.setStatus(`Права admin для ${email} обновлены`, 'warning');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось отозвать роль admin', 'error');
    }
  }

  view.bindSubmit(submit);
  view.bindRefresh(loadAdmins);
  loadAdmins();

  return {
    submit,
    reload: loadAdmins,
  };
}
