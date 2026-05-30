export interface ModerationTerm {
  term: string;
  normalized: string;
  severity: 'hard' | 'soft';
  source?: string;
}

export interface ModerationImage {
  hash: string;
  source?: string;
}

export interface ModerationState {
  source_service?: string;
  entity_type?: string;
  entity_id?: string;
  field_name?: string;
  payload_type?: 'text' | 'image' | string;
  raw_text?: string;
  moderated_text?: string;
  image_hash?: string;
  image_status?: string;
  needs_blur?: boolean;
  updated_at?: string;
}
