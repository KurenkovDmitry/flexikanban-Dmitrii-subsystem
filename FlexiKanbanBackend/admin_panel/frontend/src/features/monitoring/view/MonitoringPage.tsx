import { useState } from 'react';

import { Badge } from '../../../shared/ui/atoms/Badge/Badge';
import { Button } from '../../../shared/ui/atoms/Button/Button';
import { DataPreview } from '../../../shared/ui/atoms/DataPreview/DataPreview';
import { EmptyState } from '../../../shared/ui/atoms/EmptyState/EmptyState';
import { Panel } from '../../../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../../../shared/ui/atoms/StatusMessage/StatusMessage';
import { SwaggerViewer } from '../../../shared/ui/organisms/SwaggerViewer/SwaggerViewer';
import type { AppConfig } from '../../../shared/types/app';
import { useMonitoringPage } from '../business/use-monitoring-page';

import './MonitoringPage.scss';

interface MonitoringPageProps {
  config: AppConfig;
}

export function MonitoringPage({ config }: MonitoringPageProps) {
  const { activeService, activeSwagger, loadLogs, loading, logs, setActiveSwagger, status } =
    useMonitoringPage(config);
  const [activePane, setActivePane] = useState<'grafana' | 'logs'>(
    config.monitoring.grafanaEmbedUrl || config.monitoring.grafanaUrl ? 'grafana' : 'logs',
  );
  const currentSwagger =
    config.monitoring.swaggerSources.find((item) => item.slug === activeSwagger) ||
    config.monitoring.swaggerSources[0];

  return (
    <div className="page-grid monitoring-page">
      <Panel
        className="monitoring-page__workspace"
        title="Monitoring Workspace"
        subtitle="Grafana и service logs собраны в одной панели без лишнего пустого пространства."
        actions={
          <div className="monitoring-page__panel-actions">
            <div className="monitoring-page__tab-switch">
              {(config.monitoring.grafanaEmbedUrl || config.monitoring.grafanaUrl) && (
                <Button
                  size="sm"
                  variant={activePane === 'grafana' ? 'primary' : 'ghost'}
                  onClick={() => setActivePane('grafana')}
                >
                  Grafana
                </Button>
              )}
              {config.monitoring.services.length ? (
                <Button
                  size="sm"
                  variant={activePane === 'logs' ? 'primary' : 'ghost'}
                  onClick={() => setActivePane('logs')}
                >
                  Logs
                </Button>
              ) : null}
            </div>
            {activePane === 'grafana' ? (
              <div className="monitoring-page__grafana-links">
                {config.monitoring.grafanaUrl ? (
                  <a className="monitoring-page__link-chip" href={config.monitoring.grafanaUrl} target="_blank" rel="noreferrer">
                    Открыть Grafana
                  </a>
                ) : null}
                {config.monitoring.grafanaExploreUrl ? (
                  <a
                    className="monitoring-page__link-chip"
                    href={config.monitoring.grafanaExploreUrl}
                    target="_blank"
                    rel="noreferrer"
                  >
                    Explore
                  </a>
                ) : null}
              </div>
            ) : null}
          </div>
        }
      >
        {activePane === 'logs' ? (
          <div className="page-grid">
            <div className="page-toolbar monitoring-page__service-chips">
              {config.monitoring.services.map((service) => (
                <Button
                  key={service}
                  size="sm"
                  variant={service === activeService ? 'primary' : 'secondary'}
                  onClick={() => void loadLogs(service)}
                >
                  {service}
                </Button>
              ))}
            </div>
            <StatusMessage tone={loading ? 'info' : 'muted'}>{status}</StatusMessage>
            <DataPreview className="monitoring-page__logs-preview">
              {logs ? `${logs.source ? `[${logs.source}]\n\n` : ''}${logs.output}` : 'Нет данных'}
            </DataPreview>
          </div>
        ) : config.monitoring.grafanaEmbedUrl ? (
          <iframe
            className="page-code-frame monitoring-page__frame"
            src={config.monitoring.grafanaEmbedUrl}
            title="Grafana overview"
            loading="lazy"
          />
        ) : (
          <EmptyState title="Grafana недоступна" description="Ссылка для просмотра пока не настроена." />
        )}
      </Panel>

      <Panel title="Спецификации API" subtitle="Спецификации сервисов собраны в одном разделе.">
        {config.monitoring.swaggerSources.length ? (
          <>
            <div className="page-toolbar monitoring-page__swagger-tabs">
              {config.monitoring.swaggerSources.map((source) => (
                <Button
                  key={source.slug}
                  size="sm"
                  variant={source.slug === currentSwagger?.slug ? 'primary' : 'secondary'}
                  onClick={() => setActiveSwagger(source.slug)}
                >
                  {source.label}
                </Button>
              ))}
            </div>
            {currentSwagger ? (
              <div className="monitoring-page__swagger-frame">
                <div className="monitoring-page__swagger-meta">
                  <Badge tone="info">{currentSwagger.slug}</Badge>
                  <a href={currentSwagger.specUrl}>Спецификация JSON</a>
                </div>
                <SwaggerViewer source={currentSwagger} />
              </div>
            ) : null}
          </>
        ) : (
          <EmptyState title="Спецификации недоступны" description="Список спецификаций пока пуст." />
        )}
      </Panel>
    </div>
  );
}
