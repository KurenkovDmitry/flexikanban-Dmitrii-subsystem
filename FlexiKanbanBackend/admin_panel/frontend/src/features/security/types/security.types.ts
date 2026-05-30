export interface AdminAccount {
  email: string;
  user_id?: string;
  roles?: string[];
}

export type DatabaseAccessLevel = 'none' | 'read' | 'write';
export type DatabaseAccessChoice = 'none' | 'write';

export interface DatabaseAccessPolicy {
  owner: DatabaseAccessLevel;
  admin: DatabaseAccessLevel;
}

export interface SsoMetadata {
  base_url?: string;
  issuer?: string;
  audience?: string;
  openid_configuration?: string;
  oauth_metadata?: string;
  jwks_url?: string;
  introspection_url?: string;
  token_endpoint?: string;
  introspection_auth_methods?: string[];
}

export interface SsoClient {
  clientId: string;
  clientSecret?: string;
  displayName?: string;
  description?: string;
  active?: boolean;
  allowIntrospection?: boolean;
}

export interface SsoState {
  metadata: SsoMetadata;
  clients: SsoClient[];
}
