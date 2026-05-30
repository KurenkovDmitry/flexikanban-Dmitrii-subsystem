import { requestJson } from './http.js';

export function fetchModerationTerms() {
  return requestJson('/admin/api/moderation/terms');
}

export function upsertModerationTerm(payload) {
  return requestJson('/admin/api/moderation/terms', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function deleteModerationTerm(normalized) {
  return requestJson(`/admin/api/moderation/terms/${encodeURIComponent(normalized)}`, {
    method: 'DELETE',
  });
}

export function fetchModerationStates(limit = 200, onlyBlurred = true) {
  const params = new URLSearchParams({
    limit: String(limit),
    only_blurred: onlyBlurred ? 'true' : 'false',
  });
  return requestJson(`/admin/api/moderation/states?${params.toString()}`);
}
