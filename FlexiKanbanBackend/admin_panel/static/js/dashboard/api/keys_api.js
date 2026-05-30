import { requestJson } from './http.js';

export function fetchKeys() {
  return requestJson('/admin/api/keys');
}

export function unlockKeys(token) {
  return requestJson('/admin/api/keys/unlock', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ token }),
  });
}

export function lockKeys() {
  return requestJson('/admin/api/keys/lock', { method: 'POST' });
}

export function saveKeys(payload) {
  return requestJson('/admin/api/keys', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function enableKey(provider, key) {
  return requestJson(`/admin/api/keys/${encodeURIComponent(provider)}/${encodeURIComponent(key)}/enable`, {
    method: 'POST',
  });
}

export function disableKey(provider, key) {
  return requestJson(`/admin/api/keys/${encodeURIComponent(provider)}/${encodeURIComponent(key)}/disable`, {
    method: 'POST',
  });
}

export function fetchKeyDetails(provider, key) {
  return requestJson(`/admin/api/keys/${encodeURIComponent(provider)}/${encodeURIComponent(key)}/details`);
}
