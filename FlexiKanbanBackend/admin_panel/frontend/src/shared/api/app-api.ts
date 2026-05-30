import { requestJson } from './http';
import type { AppConfig } from '../types/app';

/**
 * Bootstrap the SPA with auth flags, feature toggles and service metadata.
 */
export function fetchAppConfig(): Promise<AppConfig> {
  return requestJson<AppConfig>('/admin/api/app-config');
}
