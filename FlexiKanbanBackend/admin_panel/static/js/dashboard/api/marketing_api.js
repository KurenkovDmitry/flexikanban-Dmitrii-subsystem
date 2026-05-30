import { requestJson } from './http.js';

export function fetchMarketingTemplates() {
  return requestJson('/admin/api/marketing/templates');
}

export function createMarketingTemplate(payload) {
  return requestJson('/admin/api/marketing/templates', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function updateMarketingTemplate(templateId, payload) {
  return requestJson(`/admin/api/marketing/templates/${encodeURIComponent(templateId)}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

export function deleteMarketingTemplate(templateId) {
  return requestJson(`/admin/api/marketing/templates/${encodeURIComponent(templateId)}`, {
    method: 'DELETE',
  });
}

export function fetchMarketingSubscribers() {
  return requestJson('/admin/api/marketing/subscribers');
}

export function fetchMarketingCampaigns() {
  return requestJson('/admin/api/marketing/campaigns');
}

export function sendMarketingCampaign(payload) {
  return requestJson('/admin/api/marketing/send', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
}
