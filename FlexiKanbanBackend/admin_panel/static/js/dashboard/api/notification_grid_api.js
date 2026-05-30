import { requestJson } from './http.js';

export function fetchNotificationGrid() {
  return requestJson('/admin/api/notification-grid');
}

export function createNotificationSlot(payload) {
  return requestJson('/admin/api/notification-grid', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function updateNotificationSlot(slotId, payload) {
  return requestJson(`/admin/api/notification-grid/${encodeURIComponent(slotId)}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function deleteNotificationSlot(slotId) {
  return requestJson(`/admin/api/notification-grid/${encodeURIComponent(slotId)}`, {
    method: 'DELETE',
  });
}
