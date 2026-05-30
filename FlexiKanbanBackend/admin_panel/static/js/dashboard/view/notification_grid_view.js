function formatTime(hour, minute) {
  const hh = String(hour).padStart(2, '0');
  const mm = String(minute).padStart(2, '0');
  return `${hh}:${mm}`;
}

export function createNotificationGridView() {
  const form = document.getElementById('notification-grid-form');
  const slotIdInput = document.getElementById('notification-grid-slot-id');
  const hourInput = document.getElementById('notification-grid-hour');
  const minuteInput = document.getElementById('notification-grid-minute');
  const labelInput = document.getElementById('notification-grid-label');
  const submitButton = document.getElementById('notification-grid-submit');
  const cancelButton = document.getElementById('notification-grid-cancel');
  const refreshButton = document.getElementById('notification-grid-refresh');
  const statusNode = document.getElementById('notification-grid-status');
  const tableBody = document.querySelector('#notification-grid-table tbody');
  const emptyNode = document.getElementById('notification-grid-empty');

  if (!form || !hourInput || !minuteInput || !labelInput || !tableBody || !statusNode || !submitButton) {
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

  function setBusy(busy) {
    submitButton.disabled = busy;
    if (refreshButton) {
      refreshButton.disabled = busy;
    }
  }

  function getFormPayload() {
    const hour = Number(hourInput.value);
    const minute = Number(minuteInput.value);
    const label = labelInput.value.trim();
    return { hour, minute, label };
  }

  function setFormMode(mode) {
    if (mode === 'edit') {
      submitButton.textContent = 'Обновить слот';
      if (cancelButton) {
        cancelButton.hidden = false;
      }
      return;
    }
    submitButton.textContent = 'Сохранить слот';
    if (cancelButton) {
      cancelButton.hidden = true;
    }
  }

  function setEditingSlot(slot) {
    if (!slot) {
      slotIdInput.value = '';
      hourInput.value = '9';
      minuteInput.value = '0';
      labelInput.value = '';
      setFormMode('create');
      return;
    }
    slotIdInput.value = slot.id || '';
    hourInput.value = String(slot.hour ?? 9);
    minuteInput.value = String(slot.minute ?? 0);
    labelInput.value = slot.label || formatTime(slot.hour, slot.minute);
    setFormMode('edit');
  }

  function getEditingSlotId() {
    return (slotIdInput.value || '').trim();
  }

  function renderSlots(slots, handlers) {
    tableBody.innerHTML = '';
    if (!Array.isArray(slots) || slots.length === 0) {
      if (emptyNode) {
        emptyNode.hidden = false;
      }
      return;
    }
    if (emptyNode) {
      emptyNode.hidden = true;
    }

    slots.forEach((slot) => {
      const tr = document.createElement('tr');

      const tdTime = document.createElement('td');
      tdTime.textContent = formatTime(slot.hour, slot.minute);

      const tdLabel = document.createElement('td');
      tdLabel.textContent = slot.label || formatTime(slot.hour, slot.minute);

      const tdId = document.createElement('td');
      tdId.textContent = slot.id;

      const tdActions = document.createElement('td');
      const editButton = document.createElement('button');
      editButton.type = 'button';
      editButton.classList.add('secondary');
      editButton.textContent = 'Изменить';
      editButton.addEventListener('click', () => handlers.edit(slot));

      const deleteButton = document.createElement('button');
      deleteButton.type = 'button';
      deleteButton.classList.add('danger');
      deleteButton.textContent = 'Удалить';
      deleteButton.addEventListener('click', () => handlers.delete(slot));

      tdActions.append(editButton, deleteButton);
      tr.append(tdTime, tdLabel, tdId, tdActions);
      tableBody.appendChild(tr);
    });
  }

  return {
    setBusy,
    setStatus,
    getFormPayload,
    setEditingSlot,
    getEditingSlotId,
    renderSlots,
    bindSubmit(handler) {
      form.addEventListener('submit', (event) => {
        event.preventDefault();
        handler();
      });
    },
    bindCancel(handler) {
      cancelButton?.addEventListener('click', handler);
    },
    bindRefresh(handler) {
      refreshButton?.addEventListener('click', handler);
    },
  };
}
