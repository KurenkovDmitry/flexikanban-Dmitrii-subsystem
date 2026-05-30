import { requestJson, sendFormData, sendJson } from '../../../shared/api/http';
import type { ModerationImage, ModerationState, ModerationTerm } from '../types/moderation.types';

export function fetchModerationTerms(): Promise<{ terms: ModerationTerm[]; eod_recheck_time?: string }> {
  return requestJson<{ terms: ModerationTerm[]; eod_recheck_time?: string }>('/admin/api/moderation/terms');
}

export function upsertModerationTerm(payload: {
  term: string;
  severity: 'hard' | 'soft';
}): Promise<{ eod_recheck_time?: string }> {
  return sendJson<{ eod_recheck_time?: string }>('/admin/api/moderation/terms', 'POST', payload);
}

export function deleteModerationTerm(normalized: string): Promise<{ eod_recheck_time?: string }> {
  return requestJson<{ eod_recheck_time?: string }>(`/admin/api/moderation/terms/${encodeURIComponent(normalized)}`, {
    method: 'DELETE',
  });
}

export function fetchModerationStates(): Promise<{ items: ModerationState[]; eod_recheck_time?: string }> {
  return requestJson<{ items: ModerationState[]; eod_recheck_time?: string }>(
    '/admin/api/moderation/states?limit=200&only_blurred=true',
  );
}

export function fetchModerationImages(): Promise<{
  images?: ModerationImage[];
  items?: ModerationImage[];
  eod_recheck_time?: string;
}> {
  return requestJson<{
    images?: ModerationImage[];
    items?: ModerationImage[];
    eod_recheck_time?: string;
  }>('/admin/api/moderation/images');
}

export function upsertModerationImage(payload: { hash: string }): Promise<{ eod_recheck_time?: string; hashes?: string[] }> {
  return sendJson<{ eod_recheck_time?: string; hashes?: string[] }>('/admin/api/moderation/images', 'POST', payload);
}

export function upsertModerationImageFile(file: File): Promise<{ eod_recheck_time?: string; hashes?: string[] }> {
  const body = new FormData();
  body.append('file', file);
  return sendFormData<{ eod_recheck_time?: string; hashes?: string[] }>('/admin/api/moderation/images', 'POST', body);
}

export function deleteModerationImage(hashValue: string): Promise<{ eod_recheck_time?: string }> {
  return requestJson<{ eod_recheck_time?: string }>(`/admin/api/moderation/images/${encodeURIComponent(hashValue)}`, {
    method: 'DELETE',
  });
}
