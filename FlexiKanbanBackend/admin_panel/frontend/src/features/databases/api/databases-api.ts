import { requestJson, sendJson } from '../../../shared/api/http';
import type { DatabaseConnection } from '../types/databases.types';

export function unlockAdminer(token: string): Promise<{ unlocked: boolean }> {
  return sendJson<{ unlocked: boolean }>('/admin/api/adminer/unlock', 'POST', token ? { token } : {});
}

export function lockAdminer(): Promise<{ status: string }> {
  return sendJson<{ status: string }>('/admin/api/adminer/lock', 'POST');
}

export function fetchAdminerConnections(): Promise<{ connections: DatabaseConnection[] }> {
  return requestJson<{ connections: DatabaseConnection[] }>('/admin/api/adminer/connections');
}
