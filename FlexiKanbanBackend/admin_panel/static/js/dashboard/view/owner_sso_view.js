export function createOwnerSsoView() {
  const form = document.getElementById('owner-sso-form');
  const displayNameInput = document.getElementById('owner-sso-display-name');
  const descriptionInput = document.getElementById('owner-sso-description');
  const allowIntrospectionInput = document.getElementById('owner-sso-allow-introspection');
  const refreshButton = document.getElementById('owner-sso-refresh');
  const statusNode = document.getElementById('owner-sso-status');
  const configNode = document.getElementById('owner-sso-config');
  const listNode = document.getElementById('owner-sso-list');
  const outputNode = document.getElementById('owner-sso-output');

  if (!form || !displayNameInput || !descriptionInput || !statusNode || !configNode || !listNode || !outputNode) {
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

  function getPayload() {
    return {
      displayName: (displayNameInput.value || '').trim(),
      description: (descriptionInput.value || '').trim(),
      allowIntrospection: !!allowIntrospectionInput.checked,
    };
  }

  function resetForm() {
    form.reset();
    allowIntrospectionInput.checked = true;
  }

  function setOutput(value) {
    outputNode.textContent = value || 'Параметры подключения и секреты появятся здесь.';
  }

  function renderMetadata(metadata) {
    configNode.innerHTML = '';
    const entries = [
      ['Base URL', metadata?.base_url],
      ['Issuer', metadata?.issuer],
      ['Audience', metadata?.audience],
      ['OpenID config', metadata?.openid_configuration],
      ['OAuth metadata', metadata?.oauth_metadata],
      ['JWKS', metadata?.jwks_url],
      ['Introspection', metadata?.introspection_url],
      ['Token endpoint', metadata?.token_endpoint],
      ['Auth methods', Array.isArray(metadata?.introspection_auth_methods) ? metadata.introspection_auth_methods.join(', ') : ''],
    ].filter(([, value]) => value);

    entries.forEach(([label, value]) => {
      const card = document.createElement('article');
      card.className = 'adminer-connection';
      const header = document.createElement('header');
      header.className = 'adminer-connection__header';
      const title = document.createElement('h4');
      title.textContent = label;
      header.appendChild(title);

      const meta = document.createElement('dl');
      meta.className = 'adminer-connection__meta';
      meta.innerHTML = `<dt>Value</dt><dd class="owner-sso-value">${String(value)}</dd>`;

      card.append(header, meta);
      configNode.appendChild(card);
    });
  }

  function renderClients(clients, handlers) {
    listNode.innerHTML = '';
    if (!Array.isArray(clients) || clients.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'status status--warning';
      empty.textContent = 'SSO клиенты ещё не созданы.';
      listNode.appendChild(empty);
      return;
    }

    clients.forEach((client) => {
      const clientId = String(client?.clientId || '').trim();
      const displayName = String(client?.displayName || '').trim() || clientId || 'unknown';
      const description = String(client?.description || '').trim();
      const active = !!client?.active;
      const allowIntrospection = !!client?.allowIntrospection;

      const card = document.createElement('article');
      card.className = 'adminer-connection';

      const header = document.createElement('header');
      header.className = 'adminer-connection__header';
      const title = document.createElement('h4');
      title.textContent = displayName;
      header.appendChild(title);

      const meta = document.createElement('dl');
      meta.className = 'adminer-connection__meta';
      meta.innerHTML = `
        <dt>Client ID</dt><dd>${clientId || '-'}</dd>
        <dt>Status</dt><dd>${active ? 'active' : 'disabled'}</dd>
        <dt>Introspection</dt><dd>${allowIntrospection ? 'enabled' : 'disabled'}</dd>
        <dt>Description</dt><dd>${description || '-'}</dd>
      `;

      const actions = document.createElement('div');
      actions.className = 'adminer-connection__actions';

      const toggleButton = document.createElement('button');
      toggleButton.type = 'button';
      toggleButton.className = active ? 'secondary' : 'primary';
      toggleButton.textContent = active ? 'Отключить' : 'Включить';
      toggleButton.addEventListener('click', () => handlers.toggle(clientId, !active));
      actions.appendChild(toggleButton);

      const rotateButton = document.createElement('button');
      rotateButton.type = 'button';
      rotateButton.textContent = 'Ротировать секрет';
      rotateButton.addEventListener('click', () => handlers.rotate(clientId));
      actions.appendChild(rotateButton);

      const deleteButton = document.createElement('button');
      deleteButton.type = 'button';
      deleteButton.className = 'danger';
      deleteButton.textContent = 'Удалить';
      deleteButton.addEventListener('click', () => handlers.remove(clientId));
      actions.appendChild(deleteButton);

      card.append(header, meta, actions);
      listNode.appendChild(card);
    });
  }

  return {
    setStatus,
    getPayload,
    resetForm,
    setOutput,
    renderMetadata,
    renderClients,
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
