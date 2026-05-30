import { requestJson, sendJson } from '../../../shared/api/http';
import type {
  DocsFeedbackPayload,
  DocsIndexResponse,
  DocsSearchOptions,
  DocsSearchResponse,
  DocsSuggestResponse,
  DocsViewResponse,
} from '../types/docs.types';

/**
 * Load the indexed markdown files exposed by the admin backend.
 */
export function fetchDocsIndex(): Promise<DocsIndexResponse> {
  return requestJson<DocsIndexResponse>('/admin/api/docs/list');
}

/**
 * Render a markdown file to HTML using the backend converter.
 */
export function fetchDocView(file: string): Promise<DocsViewResponse> {
  const params = new URLSearchParams({ file });
  return requestJson<DocsViewResponse>(`/admin/api/docs/view?${params.toString()}`);
}

/**
 * Run content search over indexed docs using the backend ranking service.
 */
export function fetchDocsSearch(query: string, options: DocsSearchOptions = {}): Promise<DocsSearchResponse> {
  const params = new URLSearchParams({ q: query });
  params.set('scope', options.scope || 'global');
  params.set('match', options.match || 'all');
  params.set('strict', options.strict ? '1' : '0');
  params.set('limit', String(options.limit || 10));
  params.set('offset', String(options.offset || 0));
  params.set('track', options.track ? '1' : '0');
  if (options.section) {
    params.set('section', options.section);
  }
  return requestJson<DocsSearchResponse>(`/admin/api/docs/search?${params.toString()}`);
}

/**
 * Request ranked doc suggestions for the sidebar and global search.
 */
export function fetchDocsSuggest(query: string, options: DocsSearchOptions = {}): Promise<DocsSuggestResponse> {
  const params = new URLSearchParams({ q: query });
  params.set('scope', options.scope || 'local');
  params.set('match', options.match || 'names');
  params.set('strict', options.strict ? '1' : '0');
  params.set('limit', String(options.limit || 8));
  if (options.section) {
    params.set('section', options.section);
  }
  return requestJson<DocsSuggestResponse>(`/admin/api/docs/suggest?${params.toString()}`);
}

/**
 * Track docs interactions to keep search popularity and related queries aligned with legacy behavior.
 */
export function sendDocsFeedback(payload: DocsFeedbackPayload): Promise<{ status: string }> {
  return sendJson<{ status: string }>('/admin/api/docs/feedback', 'POST', payload);
}
