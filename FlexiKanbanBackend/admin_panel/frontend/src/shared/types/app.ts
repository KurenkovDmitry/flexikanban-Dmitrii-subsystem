export interface SwaggerSourceConfig {
  slug: string;
  label: string;
  uiUrl: string;
  specUrl: string;
}

export interface AppConfig {
  auth: {
    role: string;
    ownerMode: boolean;
    ownerEmail: string;
  };
  links: {
    logout: string;
    docs: string;
    legacyDashboard: string;
  };
  features: {
    keysEnabled: boolean;
    notificationGridEnabled: boolean;
    moderationEnabled: boolean;
    moderationAdminConfigured: boolean;
    adminerAvailable: boolean;
    adminerRequiresToken: boolean;
    adminerAccessLevel: 'none' | 'read' | 'write';
  };
  monitoring: {
    services: string[];
    grafanaUrl: string | null;
    grafanaEmbedUrl: string | null;
    grafanaExploreUrl: string | null;
    swaggerSources: SwaggerSourceConfig[];
  };
  moderation: {
    eodRecheckTime: string;
  };
  frontend: {
    publicBase: string;
  };
}
