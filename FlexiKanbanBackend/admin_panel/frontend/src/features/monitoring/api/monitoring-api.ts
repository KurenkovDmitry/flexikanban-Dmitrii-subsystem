import { requestJson } from '../../../shared/api/http';
import type { LogsPayload } from '../types/monitoring.types';

/**
 * Load latest service logs from the existing admin backend.
 */
export function fetchServiceLogs(service: string): Promise<LogsPayload> {
  return requestJson<LogsPayload>(`/admin/api/logs/${encodeURIComponent(service)}`);
}
