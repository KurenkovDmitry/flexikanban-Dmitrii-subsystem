import { requestJson } from './http.js';

export function createUserAccessRequest(userId, reason, accessScope, deliveryChannel, expiresHours) {
  return requestJson('/admin/api/user-access/request', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      user_id: userId,
      reason,
      access_scope: accessScope,
      delivery_channel: deliveryChannel,
      expires_hours: expiresHours,
    }),
  });
}

export function fetchUserAccessRequests(userId) {
  return requestJson(`/admin/api/user-access/${encodeURIComponent(userId)}/requests`);
}

export function fetchUserInsights(userId) {
  return requestJson(`/admin/api/user-access/${encodeURIComponent(userId)}/insights`);
}

export function createUserSimulation(userId) {
  return requestJson(`/admin/api/user-access/${encodeURIComponent(userId)}/simulate`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({}),
  });
}
