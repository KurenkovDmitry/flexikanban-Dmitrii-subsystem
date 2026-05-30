import { requestJson } from './http.js';

export function unlockAdminer(token) {
  const payload = token ? { token } : {};
  return requestJson('/admin/api/adminer/unlock', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function lockAdminer() {
  return requestJson('/admin/api/adminer/lock', { method: 'POST' });
}

export function fetchAdminerConnections() {
  return requestJson('/admin/api/adminer/connections');
}
