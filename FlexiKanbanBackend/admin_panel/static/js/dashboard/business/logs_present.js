import { fetchServiceLogs } from '../api/logs_api.js';
import { createLogsView } from '../view/logs_view.js';

export function initLogsPresenter() {
  const view = createLogsView();
  if (!view) {
    return null;
  }

  async function load(service) {
    if (!service) {
      return;
    }
    view.setLoading();
    try {
      const payload = await fetchServiceLogs(service);
      view.setOutput(payload);
    } catch (error) {
      view.setError(error?.message || 'Ошибка получения логов');
    }
  }

  view.bindSelect(load);
  return { load };
}
