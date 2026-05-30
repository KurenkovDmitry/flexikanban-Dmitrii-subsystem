export function createOwnerSecurityView() {
  const form = document.getElementById('owner-ip-form');
  const input = document.getElementById('owner-ip-value');
  const refreshButton = document.getElementById('owner-ip-refresh');
  const list = document.getElementById('owner-ip-list');
  const statusNode = document.getElementById('owner-ip-status');

  if (!form || !input || !list || !statusNode) {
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

  function clearInput() {
    input.value = '';
  }

  function getIp() {
    return (input.value || '').trim();
  }

  function renderIps(ips, handlers) {
    list.innerHTML = '';
    if (!Array.isArray(ips) || ips.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'status status--warning';
      empty.textContent = 'Список пуст. Если удалите все IP, доступ владельца станет без ограничений.';
      list.appendChild(empty);
      return;
    }

    ips.forEach((ip) => {
      const card = document.createElement('article');
      card.className = 'adminer-connection';

      const header = document.createElement('header');
      header.className = 'adminer-connection__header';
      const title = document.createElement('h4');
      title.textContent = ip;
      header.appendChild(title);

      const actions = document.createElement('div');
      actions.className = 'adminer-connection__actions';

      const removeButton = document.createElement('button');
      removeButton.type = 'button';
      removeButton.className = 'danger';
      removeButton.textContent = 'Удалить';
      removeButton.addEventListener('click', () => handlers.remove(ip));

      actions.appendChild(removeButton);
      card.append(header, actions);
      list.appendChild(card);
    });
  }

  return {
    setStatus,
    clearInput,
    getIp,
    renderIps,
    bindSubmit(handler) {
      form.addEventListener('submit', (event) => {
        event.preventDefault();
        handler();
      });
    },
    bindRefresh(handler) {
      refreshButton?.addEventListener('click', handler);
    },
  };
}
