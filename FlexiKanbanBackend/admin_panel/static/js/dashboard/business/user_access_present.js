import {
  createUserAccessRequest,
  createUserSimulation,
  fetchUserAccessRequests,
  fetchUserInsights,
} from '../api/user_access_api.js';
import { createUserAccessView } from '../view/user_access_view.js';

function isUuid(value) {
  return /^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-5][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$/.test(value);
}

export function initUserAccessPresenter() {
  const view = createUserAccessView();
  if (!view) {
    return null;
  }

  async function requestAccess() {
    const userId = view.getUserId();
    if (!isUuid(userId)) {
      view.setStatus('Введите корректный UUID пользователя', 'error');
      return;
    }
    const reason = view.getReason();
    const accessScope = view.getAccessScope();
    const deliveryChannel = view.getDeliveryChannel();
    const expiresHours = view.getExpiresHours();

    view.setStatus('Создание запроса доступа...', 'message');
    try {
      const payload = await createUserAccessRequest(userId, reason, accessScope, deliveryChannel, expiresHours);
      const link = payload?.approve_url || '';
      view.setApproveLink(link || 'Ссылка не получена');
      const recipient = payload?.delivery?.recipient ? ` Получатель: ${payload.delivery.recipient}.` : '';
      view.setStatus(`Запрос создан и отправлен через ${deliveryChannel}.${recipient}`, 'warning');
      await loadRequests();
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось создать запрос', 'error');
    }
  }

  async function loadRequests() {
    const userId = view.getUserId();
    if (!isUuid(userId)) {
      view.setStatus('Введите UUID пользователя, чтобы загрузить историю', 'error');
      return;
    }

    view.setStatus('Загрузка истории запросов...', 'message');
    try {
      const payload = await fetchUserAccessRequests(userId);
      const requests = Array.isArray(payload?.requests) ? payload.requests : [];
      view.setRequests(JSON.stringify(requests, null, 2));
      view.setStatus(`История запросов: ${requests.length}`, 'muted');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось загрузить историю', 'error');
    }
  }

  async function loadInsights() {
    const userId = view.getUserId();
    if (!isUuid(userId)) {
      view.setStatus('Введите корректный UUID пользователя', 'error');
      return;
    }

    view.setStatus('Загрузка сводки пользователя...', 'message');
    try {
      const payload = await fetchUserInsights(userId);
      view.setInsights(JSON.stringify(payload, null, 2));
      view.setStatus('Сводка загружена', 'message');
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось получить сводку', 'error');
    }
  }

  async function startSimulation() {
    const userId = view.getUserId();
    if (!isUuid(userId)) {
      view.setStatus('Введите корректный UUID пользователя', 'error');
      return;
    }

    view.setStatus('Выпуск временного impersonation token...', 'message');
    try {
      const payload = await createUserSimulation(userId);
      view.setSimulation(JSON.stringify(payload, null, 2));
      view.setStatus(
        payload?.delete_access
          ? 'Симуляция запущена, delete-разрешение включено.'
          : 'Симуляция запущена. Delete требует отдельного согласия.',
        'message',
      );
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось запустить симуляцию', 'error');
    }
  }

  view.bindSubmit(requestAccess);
  view.bindRefreshRequests(loadRequests);
  view.bindLoadInsights(loadInsights);
  view.bindStartSimulation(startSimulation);
  view.setApproveLink('Ссылка подтверждения появится здесь.');
  view.setRequests('История запросов будет показана здесь.');
  view.setInsights('Сводка пользователя будет показана здесь.');
  view.setSimulation('Симуляция пользователя будет показана здесь.');

  return {
    requestAccess,
    loadRequests,
    loadInsights,
    startSimulation,
  };
}
