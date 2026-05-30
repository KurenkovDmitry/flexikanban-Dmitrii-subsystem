export function createOwnerAdminView() {
  const form = document.getElementById('owner-admin-form');
  const emailInput = document.getElementById('owner-admin-email');
  const refreshButton = document.getElementById('owner-admin-refresh');
  const statusNode = document.getElementById('owner-admin-status');
  const listNode = document.getElementById('owner-admin-list');
  const outputNode = document.getElementById('owner-admin-output');

  if (!form || !emailInput || !statusNode || !listNode || !outputNode) {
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

  function getEmail() {
    return (emailInput.value || '').trim().toLowerCase();
  }

  function setOutput(value) {
    outputNode.textContent = value || 'Результат операции появится здесь.';
  }

  function renderAdmins(admins, handlers) {
    listNode.innerHTML = '';
    if (!Array.isArray(admins) || admins.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'status status--warning';
      empty.textContent = 'Аккаунты с ролью admin не найдены.';
      listNode.appendChild(empty);
      return;
    }

    admins.forEach((admin) => {
      const email = String(admin?.email || '').trim().toLowerCase();
      const userId = String(admin?.user_id || '').trim();
      const roles = Array.isArray(admin?.roles) ? admin.roles.map((role) => String(role)) : [];

      const card = document.createElement('article');
      card.className = 'adminer-connection';

      const header = document.createElement('header');
      header.className = 'adminer-connection__header';
      const title = document.createElement('h4');
      title.textContent = email || 'unknown';
      header.appendChild(title);

      const meta = document.createElement('dl');
      meta.className = 'adminer-connection__meta';
      meta.innerHTML = `
        <dt>User ID</dt><dd>${userId || '-'}</dd>
        <dt>Roles</dt><dd>${roles.length ? roles.join(', ') : '-'}</dd>
      `;

      const actions = document.createElement('div');
      actions.className = 'adminer-connection__actions';
      const revokeButton = document.createElement('button');
      revokeButton.type = 'button';
      revokeButton.className = 'danger';
      revokeButton.textContent = 'Забрать admin';
      revokeButton.addEventListener('click', () => handlers.revoke(email));
      actions.appendChild(revokeButton);

      card.append(header, meta, actions);
      listNode.appendChild(card);
    });
  }

  return {
    setStatus,
    getEmail,
    setOutput,
    renderAdmins,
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
