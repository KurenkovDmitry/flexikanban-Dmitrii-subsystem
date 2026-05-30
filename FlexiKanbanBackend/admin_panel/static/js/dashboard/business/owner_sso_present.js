import {
  createSsoClient,
  deleteSsoClient,
  fetchSsoState,
  rotateSsoClientSecret,
  updateSsoClient,
} from '../api/owner_sso_api.js';
import { createOwnerSsoView } from '../view/owner_sso_view.js';

function buildConnectionOutput(metadata, client) {
  const baseUrl = String(metadata?.base_url || metadata?.issuer || '').trim();
  const issuer = String(metadata?.issuer || '').trim();
  const audience = String(metadata?.audience || '').trim();
  const jwks = String(metadata?.jwks_url || '').trim();
  const introspection = String(metadata?.introspection_url || '').trim();
  const clientId = String(client?.clientId || '').trim();
  const clientSecret = String(client?.clientSecret || '').trim();

  return [
    'Передать интегратору:',
    `base_url: ${baseUrl}`,
    `issuer: ${issuer}`,
    `audience: ${audience}`,
    `jwks_url: ${jwks}`,
    `introspection_url: ${introspection}`,
    `client_id: ${clientId}`,
    `client_secret: ${clientSecret}`,
    '',
    'Проверка с ноутбука:',
    `curl -u '${clientId}:${clientSecret}' -X POST ${introspection} -d 'token=<access_token>'`,
  ].join('\n');
}

export function initOwnerSsoPresenter() {
  const view = createOwnerSsoView();
  if (!view) {
    return null;
  }

  let cachedMetadata = {};

  async function loadState() {
    view.setStatus('Загрузка SSO конфигурации...', 'message');
    try {
      const payload = await fetchSsoState();
      const metadata = payload?.metadata && typeof payload.metadata === 'object' ? payload.metadata : {};
      const clients = Array.isArray(payload?.clients) ? payload.clients : [];
      cachedMetadata = metadata;
      clients.sort((left, right) => {
        const leftName = String(left?.displayName || left?.clientId || '').toLowerCase();
        const rightName = String(right?.displayName || right?.clientId || '').toLowerCase();
        return leftName.localeCompare(rightName);
      });
      view.renderMetadata(metadata);
      view.renderClients(clients, {
        toggle: toggleClient,
        rotate: rotateSecret,
        remove: removeClient,
      });
      view.setStatus(`SSO клиентов: ${clients.length}`, 'muted');
    } catch (error) {
      view.renderMetadata({});
      view.renderClients([], {
        toggle: toggleClient,
        rotate: rotateSecret,
        remove: removeClient,
      });
      view.setStatus(error?.message || 'Не удалось загрузить SSO состояние', 'error');
    }
  }

  async function submit() {
    const payload = view.getPayload();
    if (!payload.displayName) {
      view.setStatus('Укажите display name для SSO клиента', 'error');
      return;
    }

    view.setStatus('Создание SSO клиента...', 'message');
    try {
      const result = await createSsoClient(payload);
      view.setOutput(buildConnectionOutput(cachedMetadata, result));
      view.resetForm();
      await loadState();
      view.setStatus('SSO клиент создан. Секрет показан один раз.', 'message');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось создать SSO клиента', 'error');
    }
  }

  async function toggleClient(clientId, active) {
    if (!clientId) {
      view.setStatus('Не указан clientId', 'error');
      return;
    }
    view.setStatus(active ? 'Включение SSO клиента...' : 'Отключение SSO клиента...', 'message');
    try {
      const result = await updateSsoClient(clientId, { active });
      view.setOutput(JSON.stringify(result, null, 2));
      await loadState();
      view.setStatus(`Клиент ${clientId} обновлён`, active ? 'message' : 'warning');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось обновить SSO клиента', 'error');
    }
  }

  async function rotateSecret(clientId) {
    if (!clientId) {
      view.setStatus('Не указан clientId', 'error');
      return;
    }
    const answer = window.confirm(`Ротировать секрет для ${clientId}? Старый секрет станет недействителен.`);
    if (!answer) {
      return;
    }

    view.setStatus('Ротация секрета...', 'message');
    try {
      const result = await rotateSsoClientSecret(clientId);
      view.setOutput(buildConnectionOutput(cachedMetadata, result));
      await loadState();
      view.setStatus(`Секрет для ${clientId} обновлён`, 'warning');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось ротировать секрет', 'error');
    }
  }

  async function removeClient(clientId) {
    if (!clientId) {
      view.setStatus('Не указан clientId', 'error');
      return;
    }
    const answer = window.confirm(`Удалить SSO клиента ${clientId}?`);
    if (!answer) {
      return;
    }

    view.setStatus('Удаление SSO клиента...', 'message');
    try {
      const result = await deleteSsoClient(clientId);
      view.setOutput(JSON.stringify(result, null, 2));
      await loadState();
      view.setStatus(`Клиент ${clientId} удалён`, 'warning');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось удалить SSO клиента', 'error');
    }
  }

  view.bindSubmit(submit);
  view.bindRefresh(loadState);
  loadState();

  return {
    reload: loadState,
  };
}
