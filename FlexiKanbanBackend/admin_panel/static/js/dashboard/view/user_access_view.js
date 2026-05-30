export function createUserAccessView() {
  const form = document.getElementById('user-access-form');
  const userIdInput = document.getElementById('user-access-user-id');
  const reasonInput = document.getElementById('user-access-reason');
  const scopeInput = document.getElementById('user-access-scope');
  const channelInput = document.getElementById('user-access-channel');
  const expiresHoursInput = document.getElementById('user-access-expires-hours');
  const statusNode = document.getElementById('user-access-status');
  const approveLinkNode = document.getElementById('user-access-approve-link');
  const requestsNode = document.getElementById('user-access-requests');
  const insightsNode = document.getElementById('user-access-insights');
  const simulationNode = document.getElementById('user-access-simulation');
  const loadInsightsButton = document.getElementById('user-access-load-insights');
  const refreshRequestsButton = document.getElementById('user-access-refresh-requests');
  const startSimulationButton = document.getElementById('user-access-start-simulation');

  if (!form || !userIdInput || !statusNode || !approveLinkNode || !requestsNode || !insightsNode || !simulationNode) {
    return null;
  }

  function setStatus(message, variant = 'muted') {
    statusNode.textContent = message || '';
    statusNode.classList.remove('status--muted', 'status--message', 'status--error', 'status--warning');
    if (variant === 'error') {
      statusNode.classList.add('status--error');
      return;
    }
    if (variant === 'warning') {
      statusNode.classList.add('status--warning');
      return;
    }
    if (variant === 'message') {
      statusNode.classList.add('status--message');
      return;
    }
    statusNode.classList.add('status--muted');
  }

  function getUserId() {
    return (userIdInput.value || '').trim();
  }

  function getReason() {
    return (reasonInput?.value || '').trim();
  }

  function getAccessScope() {
    return (scopeInput?.value || 'insights').trim();
  }

  function getDeliveryChannel() {
    return (channelInput?.value || 'email').trim();
  }

  function getExpiresHours() {
    return Number(expiresHoursInput?.value || '24') || 24;
  }

  function setApproveLink(link) {
    approveLinkNode.textContent = link || 'Ссылка подтверждения появится здесь.';
  }

  function setRequests(data) {
    requestsNode.textContent = data || 'История запросов будет показана здесь.';
  }

  function setInsights(data) {
    insightsNode.textContent = data || 'Сводка пользователя будет показана здесь.';
  }

  function setSimulation(data) {
    simulationNode.textContent = data || 'Симуляция пользователя будет показана здесь.';
  }

  return {
    setStatus,
    getUserId,
    getReason,
    getAccessScope,
    getDeliveryChannel,
    getExpiresHours,
    setApproveLink,
    setRequests,
    setInsights,
    setSimulation,
    bindSubmit(handler) {
      form.addEventListener('submit', (event) => {
        event.preventDefault();
        handler();
      });
    },
    bindLoadInsights(handler) {
      loadInsightsButton?.addEventListener('click', handler);
    },
    bindRefreshRequests(handler) {
      refreshRequestsButton?.addEventListener('click', handler);
    },
    bindStartSimulation(handler) {
      startSimulationButton?.addEventListener('click', handler);
    },
  };
}
