function toText(value) {
  if (value === null || value === undefined) {
    return '';
  }
  return String(value);
}

function trimPreview(value, maxLen = 180) {
  const text = toText(value).replace(/\s+/g, ' ').trim();
  if (!text) {
    return '—';
  }
  if (text.length <= maxLen) {
    return text;
  }
  return `${text.slice(0, maxLen)}…`;
}

function severityBadge(severity) {
  const value = toText(severity).trim().toLowerCase();
  if (value === 'soft') {
    return 'soft';
  }
  return 'hard';
}

export function createModerationView() {
  const panel = document.getElementById('moderation-panel');
  const form = document.getElementById('moderation-term-form');
  const termInput = document.getElementById('moderation-term-input');
  const severitySelect = document.getElementById('moderation-term-severity');
  const submitButton = document.getElementById('moderation-term-submit');
  const refreshTermsButton = document.getElementById('moderation-terms-refresh');
  const blurToggleButton = document.getElementById('moderation-toggle-blur');
  const refreshStatesButton = document.getElementById('moderation-states-refresh');
  const statusNode = document.getElementById('moderation-status');
  const termsTableBody = document.querySelector('#moderation-terms-table tbody');
  const termsEmptyNode = document.getElementById('moderation-terms-empty');
  const statesTableBody = document.querySelector('#moderation-states-table tbody');
  const statesEmptyNode = document.getElementById('moderation-states-empty');

  if (!panel || !form || !termInput || !severitySelect || !submitButton || !statusNode || !termsTableBody || !statesTableBody) {
    return null;
  }

  let blurEnabled = panel.dataset.blur !== 'off';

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

  function setBusy(busy) {
    submitButton.disabled = busy;
    if (refreshTermsButton) {
      refreshTermsButton.disabled = busy;
    }
    if (refreshStatesButton) {
      refreshStatesButton.disabled = busy;
    }
    if (blurToggleButton) {
      blurToggleButton.disabled = busy;
    }
  }

  function getFormPayload() {
    return {
      term: (termInput.value || '').trim(),
      severity: (severitySelect.value || 'hard').trim().toLowerCase() || 'hard',
    };
  }

  function clearForm() {
    termInput.value = '';
    severitySelect.value = 'hard';
  }

  function setBlur(enabled) {
    blurEnabled = Boolean(enabled);
    panel.dataset.blur = blurEnabled ? 'on' : 'off';
    if (blurToggleButton) {
      blurToggleButton.textContent = blurEnabled ? 'Показать текст' : 'Включить blur';
    }
  }

  function renderTerms(terms, handlers) {
    termsTableBody.innerHTML = '';
    if (!Array.isArray(terms) || terms.length === 0) {
      if (termsEmptyNode) {
        termsEmptyNode.hidden = false;
      }
      return;
    }
    if (termsEmptyNode) {
      termsEmptyNode.hidden = true;
    }

    terms.forEach((term) => {
      const tr = document.createElement('tr');

      const tdTerm = document.createElement('td');
      const termSpan = document.createElement('span');
      termSpan.className = 'moderation-sensitive moderation-text';
      termSpan.textContent = toText(term.term || '');
      tdTerm.appendChild(termSpan);

      const tdNormalized = document.createElement('td');
      const normalizedValue = toText(term.normalized || '');
      const normalizedSpan = document.createElement('span');
      normalizedSpan.className = 'moderation-sensitive moderation-text';
      normalizedSpan.title = normalizedValue;
      normalizedSpan.textContent = trimPreview(normalizedValue, 96);
      tdNormalized.appendChild(normalizedSpan);

      const tdSeverity = document.createElement('td');
      const severityValue = severityBadge(term.severity);
      const severityMark = document.createElement('span');
      severityMark.className = `moderation-severity moderation-severity--${severityValue}`;
      severityMark.textContent = severityValue;
      tdSeverity.appendChild(severityMark);

      const tdSource = document.createElement('td');
      tdSource.textContent = toText(term.source || '—');

      const tdActions = document.createElement('td');
      const switchButton = document.createElement('button');
      switchButton.type = 'button';
      switchButton.classList.add('secondary');
      switchButton.textContent = severityValue === 'hard' ? 'Сделать soft' : 'Сделать hard';
      switchButton.addEventListener('click', () => handlers.toggleSeverity(term));

      const deleteButton = document.createElement('button');
      deleteButton.type = 'button';
      deleteButton.classList.add('danger');
      deleteButton.textContent = 'Удалить';
      deleteButton.addEventListener('click', () => handlers.removeTerm(term));

      tdActions.append(switchButton, deleteButton);
      tr.append(tdTerm, tdNormalized, tdSeverity, tdSource, tdActions);
      termsTableBody.appendChild(tr);
    });
  }

  function renderStates(states) {
    statesTableBody.innerHTML = '';
    if (!Array.isArray(states) || states.length === 0) {
      if (statesEmptyNode) {
        statesEmptyNode.hidden = false;
      }
      return;
    }
    if (statesEmptyNode) {
      statesEmptyNode.hidden = true;
    }

    states.forEach((state) => {
      const tr = document.createElement('tr');

      const tdSource = document.createElement('td');
      const sourceValue = toText(state.source_service || '—');
      tdSource.title = sourceValue;
      tdSource.textContent = trimPreview(sourceValue, 48);

      const tdEntity = document.createElement('td');
      const entityValue = `${toText(state.entity_type || '—')}:${toText(state.entity_id || '—')}`;
      tdEntity.title = entityValue;
      tdEntity.textContent = trimPreview(entityValue, 84);

      const tdField = document.createElement('td');
      tdField.textContent = toText(state.field_name || '—');

      const tdOriginal = document.createElement('td');
      const originalSpan = document.createElement('span');
      originalSpan.className = 'moderation-sensitive moderation-text';
      originalSpan.title = toText(state.raw_text || '');
      originalSpan.textContent = trimPreview(state.raw_text || '');
      tdOriginal.appendChild(originalSpan);

      const tdModerated = document.createElement('td');
      const moderatedSpan = document.createElement('span');
      moderatedSpan.className = 'moderation-sensitive moderation-text';
      moderatedSpan.title = toText(state.moderated_text || '');
      moderatedSpan.textContent = trimPreview(state.moderated_text || '');
      tdModerated.appendChild(moderatedSpan);

      const tdUpdated = document.createElement('td');
      tdUpdated.textContent = trimPreview(state.updated_at || '', 40);

      tr.append(tdSource, tdEntity, tdField, tdOriginal, tdModerated, tdUpdated);
      statesTableBody.appendChild(tr);
    });
  }

  setBlur(blurEnabled);

  return {
    setStatus,
    setBusy,
    getFormPayload,
    clearForm,
    setBlur,
    isBlurEnabled() {
      return blurEnabled;
    },
    renderTerms,
    renderStates,
    bindSubmit(handler) {
      form.addEventListener('submit', (event) => {
        event.preventDefault();
        handler();
      });
    },
    bindRefreshTerms(handler) {
      refreshTermsButton?.addEventListener('click', handler);
    },
    bindRefreshStates(handler) {
      refreshStatesButton?.addEventListener('click', handler);
    },
    bindToggleBlur(handler) {
      blurToggleButton?.addEventListener('click', handler);
    },
  };
}
