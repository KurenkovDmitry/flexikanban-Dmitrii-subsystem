import { requestJson } from './http.js';

export function fetchServiceLogs(service) {
  return requestJson(`/admin/api/logs/${encodeURIComponent(service)}`);
}
