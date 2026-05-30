import { useEffect, useState } from 'react';
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';

import { fetchAppConfig } from '../shared/api/app-api';
import { EmptyState } from '../shared/ui/atoms/EmptyState/EmptyState';
import { Panel } from '../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../shared/ui/atoms/StatusMessage/StatusMessage';
import type { AppConfig } from '../shared/types/app';
import { AppShell, type NavigationItem } from '../shared/ui/organisms/AppShell/AppShell';
import { DatabasesPage } from '../features/databases/view/DatabasesPage';
import { DocsPage } from '../features/docs/view/DocsPage';
import { KeysPage } from '../features/keys/view/KeysPage';
import { MarketingPage } from '../features/marketing/view/MarketingPage';
import { ModerationPage } from '../features/moderation/view/ModerationPage';
import { MonitoringPage } from '../features/monitoring/view/MonitoringPage';
import { NotificationsPage } from '../features/notifications/view/NotificationsPage';
import { OverviewPage } from '../features/overview/view/OverviewPage';
import { SecurityPage } from '../features/security/view/SecurityPage';
import { UserAccessPage } from '../features/user-access/view/UserAccessPage';
import { applyTheme, loadStoredTheme, storeTheme } from '../shared/lib/theme';
import type { AppTheme } from '../shared/types/theme';

function buildNavigation(config: AppConfig): NavigationItem[] {
  const items: NavigationItem[] = [
    {
      to: '/',
      label: 'Overview',
      description: 'Сводка модулей и быстрые переходы.',
    },
    {
      to: '/monitoring',
      label: 'Monitoring',
      description: 'Логи, Grafana и Swagger.',
    },
    {
      to: '/security',
      label: 'Security',
      description: 'Права доступа и доверенные клиенты.',
    },
  ];

  if (config.features.moderationEnabled) {
    items.push({
      to: '/moderation',
      label: 'Moderation',
      description: 'Словарь терминов и blur states.',
    });
  }

  if (config.features.notificationGridEnabled) {
    items.push({
      to: '/notifications',
      label: 'Notifications',
      description: 'Редактор временных слотов.',
    });
  }

  if (config.features.keysEnabled) {
    items.push({
      to: '/keys',
      label: 'API Keys',
      description: 'Ключи доступа и подробности по провайдерам.',
    });
  }

  if (config.features.adminerAvailable && config.features.adminerAccessLevel !== 'none') {
    items.push({
      to: '/databases',
      label: 'Databases',
      description: 'Подключения к базам данных.',
    });
  }

  items.push({
    to: '/docs',
    label: 'Docs',
    description: 'Документация и поиск по материалам.',
  });

  return items;
}

function LoadingScreen() {
  return (
    <div className="page-grid" style={{ padding: '1.25rem' }}>
      <Panel title="Загрузка панели" subtitle="Подготавливаем данные и разделы.">
        <StatusMessage tone="info">Подождите, страница загружается.</StatusMessage>
      </Panel>
    </div>
  );
}

export function App() {
  const [config, setConfig] = useState<AppConfig | null>(null);
  const [error, setError] = useState('');
  const [theme, setTheme] = useState<AppTheme>(() => loadStoredTheme());

  useEffect(() => {
    void (async () => {
      try {
        setConfig(await fetchAppConfig());
      } catch (nextError) {
        setError(nextError instanceof Error ? nextError.message : 'Не удалось загрузить данные панели.');
      }
    })();
  }, []);

  useEffect(() => {
    applyTheme(theme);
    storeTheme(theme);
  }, [theme]);

  if (error) {
    return (
      <div className="page-grid" style={{ padding: '1.25rem' }}>
        <EmptyState title="Панель не загрузилась" description={error} />
      </div>
    );
  }

  if (!config) {
    return <LoadingScreen />;
  }

  const basename = (import.meta.env.BASE_URL || '/').replace(/\/$/, '') || '/';
  const navigation = buildNavigation(config);

  return (
    <BrowserRouter basename={basename}>
      <AppShell
        logoutUrl={config.links.logout}
        navigation={navigation}
        onThemeChange={setTheme}
        role={config.auth.role}
        theme={theme}
      >
        <Routes>
          <Route path="/" element={<OverviewPage config={config} />} />
          <Route path="/monitoring" element={<MonitoringPage config={config} />} />
          <Route path="/security" element={<SecurityPage config={config} />} />
          <Route path="/user-access" element={<UserAccessPage />} />
          <Route path="/marketing" element={<MarketingPage />} />
          <Route
            path="/moderation"
            element={<ModerationPage eodTime={config.moderation.eodRecheckTime} />}
          />
          <Route path="/notifications" element={<NotificationsPage />} />
          <Route path="/keys" element={<KeysPage />} />
          <Route path="/databases" element={<DatabasesPage config={config} />} />
          <Route path="/docs" element={<DocsPage />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </AppShell>
    </BrowserRouter>
  );
}
