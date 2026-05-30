import { requestJson, sendJson } from '../../../shared/api/http';
import type { KeyDetailsPayload, KeysPayload } from '../types/keys.types';

export function fetchKeys(): Promise<KeysPayload> {
  return requestJson<KeysPayload>('/admin/api/keys');
}

export function unlockKeys(token: string): Promise<{ status: string }> {
  return sendJson<{ status: string }>('/admin/api/keys/unlock', 'POST', { token });
}

export function lockKeys(): Promise<{ status: string }> {
  return sendJson<{ status: string }>('/admin/api/keys/lock', 'POST');
}

export function saveKeys(payload: Record<string, unknown>): Promise<KeysPayload> {
  return sendJson<KeysPayload>('/admin/api/keys', 'POST', payload);
}

export function enableKey(provider: string, key: string): Promise<KeysPayload> {
  return sendJson<KeysPayload>(
    `/admin/api/keys/${encodeURIComponent(provider)}/${encodeURIComponent(key)}/enable`,
    'POST',
  );
}

export function disableKey(provider: string, key: string): Promise<KeysPayload> {
  return sendJson<KeysPayload>(
    `/admin/api/keys/${encodeURIComponent(provider)}/${encodeURIComponent(key)}/disable`,
    'POST',
  );
}

export function fetchKeyDetails(provider: string, key: string): Promise<KeyDetailsPayload> {
  return requestJson<KeyDetailsPayload>(
    `/admin/api/keys/${encodeURIComponent(provider)}/${encodeURIComponent(key)}/details`,
  );
}
