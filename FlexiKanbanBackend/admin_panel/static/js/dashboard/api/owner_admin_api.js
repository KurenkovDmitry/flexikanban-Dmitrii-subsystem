import { requestJson } from './http.js';

export function fetchAdminRoles() {
  return requestJson('/admin/api/security/admins');
}

export function grantAdminRole(email) {
  return requestJson('/admin/api/security/grant-admin', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email }),
  });
}

export function revokeAdminRole(email) {
  return requestJson(`/admin/api/security/admins/${encodeURIComponent(email)}`, {
    method: 'DELETE',
  });
}
