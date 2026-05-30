import { requestJson } from './http.js';

export function fetchSsoState() {
  return requestJson('/admin/api/security/sso');
}

export function createSsoClient(payload) {
  return requestJson('/admin/api/security/sso/clients', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function updateSsoClient(clientId, payload) {
  return requestJson(`/admin/api/security/sso/clients/${encodeURIComponent(clientId)}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function rotateSsoClientSecret(clientId) {
  return requestJson(`/admin/api/security/sso/clients/${encodeURIComponent(clientId)}/rotate-secret`, {
    method: 'POST',
  });
}

export function deleteSsoClient(clientId) {
  return requestJson(`/admin/api/security/sso/clients/${encodeURIComponent(clientId)}`, {
    method: 'DELETE',
  });
}
