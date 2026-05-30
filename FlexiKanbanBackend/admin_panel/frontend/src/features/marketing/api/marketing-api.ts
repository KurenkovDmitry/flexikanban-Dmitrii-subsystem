import { requestJson, sendJson } from '../../../shared/api/http';
import type { MarketingCampaign, MarketingTemplate } from '../types/marketing.types';

export function fetchMarketingTemplates(): Promise<{ templates: MarketingTemplate[]; total: number }> {
  return requestJson<{ templates: MarketingTemplate[]; total: number }>('/admin/api/marketing/templates');
}

export function createMarketingTemplate(payload: Record<string, unknown>): Promise<MarketingTemplate> {
  return sendJson<MarketingTemplate>('/admin/api/marketing/templates', 'POST', payload);
}

export function updateMarketingTemplate(templateId: string, payload: Record<string, unknown>): Promise<MarketingTemplate> {
  return sendJson<MarketingTemplate>(`/admin/api/marketing/templates/${encodeURIComponent(templateId)}`, 'PUT', payload);
}

export function deleteMarketingTemplate(templateId: string): Promise<{ deleted: boolean }> {
  return requestJson<{ deleted: boolean }>(`/admin/api/marketing/templates/${encodeURIComponent(templateId)}`, {
    method: 'DELETE',
  });
}

export function fetchMarketingSubscribers(): Promise<{ emails: string[]; total: number }> {
  return requestJson<{ emails: string[]; total: number }>('/admin/api/marketing/subscribers');
}

export function fetchMarketingCampaigns(): Promise<{ campaigns: MarketingCampaign[]; total: number }> {
  return requestJson<{ campaigns: MarketingCampaign[]; total: number }>('/admin/api/marketing/campaigns');
}

export function sendMarketingCampaign(payload: Record<string, unknown>): Promise<Record<string, unknown>> {
  return sendJson<Record<string, unknown>>('/admin/api/marketing/send', 'POST', payload);
}

export function sendMarketingMaintenanceNotice(payload: Record<string, unknown>): Promise<Record<string, unknown>> {
  return sendJson<Record<string, unknown>>('/admin/api/marketing/maintenance/send', 'POST', payload);
}
