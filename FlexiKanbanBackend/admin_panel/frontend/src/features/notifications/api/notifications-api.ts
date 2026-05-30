import { requestJson, sendJson } from '../../../shared/api/http';
import type { NotificationGridResponse, NotificationSlot } from '../types/notifications.types';

export function fetchNotificationGrid(): Promise<NotificationGridResponse> {
  return requestJson<NotificationGridResponse>('/admin/api/notification-grid');
}

export function createNotificationSlot(payload: Omit<NotificationSlot, 'id'>): Promise<NotificationGridResponse> {
  return sendJson<NotificationGridResponse>('/admin/api/notification-grid', 'POST', payload);
}

export function updateNotificationSlot(slotId: string, payload: Omit<NotificationSlot, 'id'>): Promise<NotificationGridResponse> {
  return sendJson<NotificationGridResponse>(`/admin/api/notification-grid/${encodeURIComponent(slotId)}`, 'PUT', payload);
}

export function deleteNotificationSlot(slotId: string): Promise<NotificationGridResponse> {
  return requestJson<NotificationGridResponse>(`/admin/api/notification-grid/${encodeURIComponent(slotId)}`, {
    method: 'DELETE',
  });
}
