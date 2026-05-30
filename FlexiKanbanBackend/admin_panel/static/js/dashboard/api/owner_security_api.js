import { requestJson } from './http.js';

export function fetchOwnerIps() {
  return requestJson('/admin/api/security/owner-ips');
}

export function addOwnerIp(ip) {
  return requestJson('/admin/api/security/owner-ips', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ ip }),
  });
}

export function deleteOwnerIp(ip) {
  return requestJson(`/admin/api/security/owner-ips/${encodeURIComponent(ip)}`, {
    method: 'DELETE',
  });
}
