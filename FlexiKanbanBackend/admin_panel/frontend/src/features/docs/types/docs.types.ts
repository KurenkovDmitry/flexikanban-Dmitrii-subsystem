export interface DocsIndexItem {
  title: string;
  file: string;
  section: string;
  mtime: number;
}

export type DocsSearchScope = 'local' | 'global';
export type DocsSearchMatch = 'all' | 'names' | 'content' | 'paths';
export type DocsFeedbackEvent = 'open_doc' | 'suggest_click' | 'search_open' | 'search_submit' | 'global_search';

export interface DocsIndexResponse {
  docs: DocsIndexItem[];
}

export interface DocsViewResponse {
  html: string;
}

export interface DocsSuggestItem {
  title: string;
  file: string;
  section: string;
  score: number;
  confidence: number;
  error_pct: number;
  popular: boolean;
  match_places: string[];
  reasons: string[];
}

export interface DocsSearchResult extends DocsSuggestItem {
  snippet: string;
  matched_variant?: string;
}

export interface DocsSuggestResponse {
  suggestions: DocsSuggestItem[];
  related_queries: string[];
}

export interface DocsSearchOptions {
  scope?: DocsSearchScope;
  match?: DocsSearchMatch;
  strict?: boolean;
  section?: string;
  limit?: number;
  offset?: number;
  track?: boolean;
}

export interface DocsFeedbackPayload {
  event: DocsFeedbackEvent;
  query?: string;
  file?: string;
}

export interface DocsSearchResponse {
  results: DocsSearchResult[];
  total: number;
  offset: number;
  limit: number;
  has_more: boolean;
  related_queries: string[];
  suggestions: DocsSuggestItem[];
}
