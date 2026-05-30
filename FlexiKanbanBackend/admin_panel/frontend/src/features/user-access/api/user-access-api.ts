import { requestJson, sendJson } from '../../../shared/api/http';
import type {
  AccessHistoryResponse,
  AccessRequestResponse,
  UserAccessDeliveryChannel,
  UserAccessScope,
  UserInsightsResponse,
  UserSimulationResponse,
} from '../types/user-access.types';

export function createUserAccessRequest(
  userId: string,
  reason: string,
  accessScope: UserAccessScope,
  deliveryChannel: UserAccessDeliveryChannel,
  expiresHours: number,
): Promise<AccessRequestResponse> {
  return sendJson<AccessRequestResponse>('/admin/api/user-access/request', 'POST', {
    user_id: userId,
    reason,
    access_scope: accessScope,
    delivery_channel: deliveryChannel,
    expires_hours: expiresHours,
  });
}

export function fetchUserAccessRequests(userId: string): Promise<AccessHistoryResponse> {
  return requestJson<AccessHistoryResponse>(`/admin/api/user-access/${encodeURIComponent(userId)}/requests`);
}

export function fetchUserInsights(userId: string): Promise<UserInsightsResponse> {
  return requestJson<UserInsightsResponse>(`/admin/api/user-access/${encodeURIComponent(userId)}/insights`);
}

export function createUserSimulation(userId: string): Promise<UserSimulationResponse> {
  return sendJson<UserSimulationResponse>(`/admin/api/user-access/${encodeURIComponent(userId)}/simulate`, 'POST', {});
}
