import { useEffect, useState } from 'react';

import type { AppConfig } from '../../../shared/types/app';
import { fetchServiceLogs } from '../api/monitoring-api';
import type { LogsPayload } from '../types/monitoring.types';

/**
 * Coordinate logs and Swagger selections for the monitoring page.
 */
export function useMonitoringPage(config: AppConfig) {
  const [activeService, setActiveService] = useState(config.monitoring.services[0] || '');
  const [activeSwagger, setActiveSwagger] = useState(config.monitoring.swaggerSources[0]?.slug || '');
  const [logs, setLogs] = useState<LogsPayload | null>(null);
  const [status, setStatus] = useState('Выберите сервис, чтобы загрузить последние логи.');
  const [loading, setLoading] = useState(false);

  async function loadLogs(service: string) {
    if (!service) {
      return;
    }

    setLoading(true);
    setStatus(`Загрузка логов ${service}...`);
    try {
      const payload = await fetchServiceLogs(service);
      setLogs(payload);
      setActiveService(service);
      setStatus(`Логи ${service} обновлены.`);
    } catch (error) {
      const message = error instanceof Error ? error.message : 'Не удалось загрузить логи';
      setStatus(message);
      setLogs({
        service,
        output: message,
      });
    } finally {
      setLoading(false);
    }
  }

  useEffect(() => {
    if (activeService) {
      void loadLogs(activeService);
    }
  }, []);

  return {
    activeService,
    activeSwagger,
    loading,
    logs,
    setActiveSwagger,
    status,
    loadLogs,
  };
}
