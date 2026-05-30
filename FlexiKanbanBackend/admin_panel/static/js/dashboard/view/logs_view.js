export function createLogsView() {
  const buttons = Array.from(document.querySelectorAll('.log-button'));
  const output = document.getElementById('logs');

  if (!output || buttons.length === 0) {
    return null;
  }

  return {
    bindSelect(handler) {
      buttons.forEach((button) => {
        button.addEventListener('click', () => {
          const service = button.dataset.service || '';
          handler(service);
        });
      });
    },
    setLoading() {
      output.textContent = 'Загрузка...';
    },
    setOutput(data) {
      const prefix = data?.source ? `[Источник: ${data.source}]\n\n` : '';
      output.textContent = `${prefix}${data?.output || 'Нет данных'}`;
    },
    setError(message) {
      output.textContent = message || 'Ошибка загрузки логов';
    },
  };
}
