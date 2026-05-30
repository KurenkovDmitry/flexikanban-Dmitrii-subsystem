import { useState } from 'react';

import { formatJson, isUuid } from '../../../shared/lib/format';
import {
  createUserAccessRequest,
  createUserSimulation,
  fetchUserAccessRequests,
  fetchUserInsights,
} from '../api/user-access-api';
import type {
  AccessRequestRecord,
  AccessRequestResponse,
  UserAccessDeliveryChannel,
  UserAccessScope,
  UserInsightsResponse,
  UserSimulationResponse,
} from '../types/user-access.types';

/**
 * Handle the user-consent flow without mixing it into unrelated admin tools.
 */
export function useUserAccessPage() {
  const [userId, setUserId] = useState('');
  const [reason, setReason] = useState('');
  const [accessScope, setAccessScope] = useState<UserAccessScope>('insights');
  const [deliveryChannel, setDeliveryChannel] = useState<UserAccessDeliveryChannel>('email');
  const [expiresHours, setExpiresHours] = useState('24');
  const [status, setStatus] = useState('Запросите подтверждение доступа или откройте историю.');
  const [approveUrl, setApproveUrl] = useState('');
  const [history, setHistory] = useState<AccessRequestRecord[]>([]);
  const [insights, setInsights] = useState<UserInsightsResponse | null>(null);
  const [simulation, setSimulation] = useState<UserSimulationResponse | null>(null);

  async function requestAccess() {
    if (!isUuid(userId)) {
      setStatus('Введите корректный UUID пользователя.');
      return;
    }

    setStatus('Создание запроса доступа...');
    try {
      const payload: AccessRequestResponse = await createUserAccessRequest(
        userId,
        reason,
        accessScope,
        deliveryChannel,
        Number(expiresHours) || 24,
      );
      setApproveUrl(payload.approve_url);
      const recipient = payload.delivery?.recipient ? ` Получатель: ${payload.delivery.recipient}.` : '';
      setStatus(`Запрос создан и отправлен через ${deliveryChannel}.${recipient}`);
      await loadHistory();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось создать запрос.');
    }
  }

  async function loadHistory() {
    if (!isUuid(userId)) {
      setStatus('Введите UUID пользователя, чтобы открыть историю.');
      return;
    }

    setStatus('Загрузка истории запросов...');
    try {
      const payload = await fetchUserAccessRequests(userId);
      setHistory(payload.requests || []);
      setStatus(`История обновлена. Запросов: ${payload.requests.length}.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось загрузить историю.');
    }
  }

  async function loadInsights() {
    if (!isUuid(userId)) {
      setStatus('Введите корректный UUID пользователя.');
      return;
    }

    setStatus('Загрузка ограниченной сводки проектов...');
    try {
      const payload = await fetchUserInsights(userId);
      setInsights(payload);
      setStatus('Сводка пользователя загружена.');
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось получить сводку.');
    }
  }

  async function startSimulation() {
    if (!isUuid(userId)) {
      setStatus('Введите корректный UUID пользователя.');
      return;
    }

    setStatus('Выпуск временного impersonation token...');
    try {
      const payload = await createUserSimulation(userId);
      setSimulation(payload);
      setStatus(payload.delete_access
        ? 'Симуляция запущена, delete-разрешение уже встроено в токен.'
        : 'Симуляция запущена. Delete по-прежнему требует отдельного согласия.');
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось создать симуляцию.');
    }
  }

  return {
    accessScope,
    approveUrl,
    deliveryChannel,
    expiresHours,
    history,
    insights,
    simulation,
    loadHistory,
    loadInsights,
    reason,
    requestAccess,
    setAccessScope,
    setDeliveryChannel,
    setExpiresHours,
    setReason,
    setSimulation,
    setUserId,
    startSimulation,
    status,
    userId,
    insightsJson: insights ? formatJson(insights) : 'Сводка будет показана после подтверждённого consent.',
    simulationJson: simulation ? formatJson(simulation) : 'Симуляция станет доступна после отдельного подтверждения пользователя.',
  };
}
