export type KeyStatus = 'active' | 'disabled' | 'missing' | 'unknown';

export interface KeyEntry {
  value: string;
  status: KeyStatus;
  failures: number;
  calls: number;
  origin?: string;
  created_at?: string | null;
  updated_at?: string | null;
}

export interface KeyProvider {
  name: string;
  keys: KeyEntry[];
  stats: Record<string, number>;
  total_requests?: number;
  error?: string | null;
}

export interface KeysPayload {
  locked?: boolean;
  unlocked?: boolean;
  providers?: KeyProvider[];
  raw?: Record<string, string[]>;
  store?: {
    revision?: number;
    updated_at?: string;
  } | null;
}

export interface KeyDetailsPayload {
  record: {
    provider: string;
    value: string;
    origin?: string;
    created_at?: string;
    updated_at?: string;
  };
  status: {
    active?: boolean;
    disabled?: boolean;
    failures?: number;
    calls?: number;
  };
  store: {
    revision?: number;
    updated_at?: string;
  };
}
