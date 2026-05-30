export type UserAccessScope = 'insights' | 'simulate' | 'delete';
export type UserAccessDeliveryChannel = 'email' | 'notification';

export interface AccessRequestRecord {
  id?: string;
  token?: string;
  user_id?: string;
  requested_by?: string;
  reason?: string;
  status?: string;
  access_scope?: UserAccessScope;
  delivery_channel?: UserAccessDeliveryChannel;
  delivery_status?: string;
  delivery_error?: string;
  created_at?: string;
  expires_at?: string;
  decided_at?: string;
}

export interface AccessRequestDelivery {
  channel?: UserAccessDeliveryChannel;
  status?: string;
  recipient?: string;
  notice_id?: string;
  message_id?: string;
  topic?: string;
}

export interface AccessRequestResponse {
  request: AccessRequestRecord;
  approve_url: string;
  message: string;
  delivery?: AccessRequestDelivery;
}

export interface AccessHistoryResponse {
  user_id: string;
  requests: AccessRequestRecord[];
}

export interface UserInsightsResponse {
  user_id: string;
  projects_total: number;
  note?: string;
  projects: Array<Record<string, unknown>>;
}

export interface UserSimulationResponse {
  user_id: string;
  acting_as?: string;
  access_token: string;
  expires_at?: string;
  delete_access: boolean;
  delete_access_expires_at?: string;
  launch_urls?: Record<string, string>;
  note?: string;
}
