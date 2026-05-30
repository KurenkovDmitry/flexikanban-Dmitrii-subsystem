import { requestJson, sendJson } from '../../../shared/api/http';
import type {
  AdminAccount,
  DatabaseAccessChoice,
  DatabaseAccessPolicy,
  SsoClient,
  SsoState,
} from '../types/security.types';

export function fetchAdminRoles(): Promise<{ admins: AdminAccount[] }> {
  return requestJson<{ admins: AdminAccount[] }>('/admin/api/security/admins');
}

export function grantAdminRole(email: string): Promise<Record<string, unknown>> {
  return sendJson<Record<string, unknown>>('/admin/api/security/grant-admin', 'POST', { email });
}

export function revokeAdminRole(email: string): Promise<Record<string, unknown>> {
  return requestJson<Record<string, unknown>>(`/admin/api/security/admins/${encodeURIComponent(email)}`, {
    method: 'DELETE',
  });
}

export function fetchSsoState(): Promise<SsoState> {
  return requestJson<SsoState>('/admin/api/security/sso');
}

export function createSsoClient(payload: {
  displayName: string;
  description: string;
  allowIntrospection: boolean;
}): Promise<SsoClient> {
  return sendJson<SsoClient>('/admin/api/security/sso/clients', 'POST', payload);
}

export function updateSsoClient(clientId: string, payload: Record<string, unknown>): Promise<Record<string, unknown>> {
  return sendJson<Record<string, unknown>>(
    `/admin/api/security/sso/clients/${encodeURIComponent(clientId)}`,
    'PUT',
    payload,
  );
}

export function rotateSsoClientSecret(clientId: string): Promise<SsoClient> {
  return sendJson<SsoClient>(
    `/admin/api/security/sso/clients/${encodeURIComponent(clientId)}/rotate-secret`,
    'POST',
  );
}

export function deleteSsoClient(clientId: string): Promise<Record<string, unknown>> {
  return requestJson<Record<string, unknown>>(
    `/admin/api/security/sso/clients/${encodeURIComponent(clientId)}`,
    {
      method: 'DELETE',
    },
  );
}

export function fetchDatabaseAccessPolicy(): Promise<{ levels: DatabaseAccessPolicy }> {
  return requestJson<{ levels: DatabaseAccessPolicy }>('/admin/api/security/db-access');
}

export function updateAdminDatabaseAccessLevel(accessLevel: DatabaseAccessChoice): Promise<{ levels: DatabaseAccessPolicy }> {
  return sendJson<{ levels: DatabaseAccessPolicy }>('/admin/api/security/db-access/admin', 'PUT', {
    accessLevel,
  });
}
