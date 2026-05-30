import {
  createNotificationSlot,
  deleteNotificationSlot,
  fetchNotificationGrid,
  updateNotificationSlot,
} from '../api/notification_grid_api.js';
import { createNotificationGridState } from '../types/notification_grid_types.js';
import { createNotificationGridView } from '../view/notification_grid_view.js';

function normalizeSlots(payload) {
  const slots = Array.isArray(payload?.slots) ? payload.slots : [];
  return slots
    .slice()
    .sort((a, b) => (a.hour - b.hour) || (a.minute - b.minute) || String(a.label || '').localeCompare(String(b.label || '')));
}

export function initNotificationGridPresenter() {
  const view = createNotificationGridView();
  if (!view) {
    return null;
  }

  const state = createNotificationGridState();

  async function load() {
    state.loading = true;
    view.setBusy(true);
    view.setStatus('Загрузка сетки...', 'message');
    try {
      const payload = await fetchNotificationGrid();
      state.slots = normalizeSlots(payload);
      view.renderSlots(state.slots, { edit: editSlot, delete: removeSlot });
      view.setStatus(`Слотов: ${state.slots.length}`, 'muted');
    } catch (error) {
      view.renderSlots([], { edit: editSlot, delete: removeSlot });
      view.setStatus(error?.message || 'Не удалось загрузить сетку', 'error');
    } finally {
      state.loading = false;
      view.setBusy(false);
    }
  }

  function resetEditing() {
    state.editingSlotId = null;
    view.setEditingSlot(null);
  }

  function editSlot(slot) {
    state.editingSlotId = slot.id;
    view.setEditingSlot(slot);
    view.setStatus(`Редактирование слота ${slot.label || slot.id}`, 'message');
  }

  async function removeSlot(slot) {
    const answer = window.confirm(`Удалить слот ${slot.label || `${slot.hour}:${slot.minute}`}?`);
    if (!answer) {
      return;
    }

    view.setBusy(true);
    view.setStatus('Удаление слота...', 'message');
    try {
      const result = await deleteNotificationSlot(slot.id);
      const affected = Number(result?.affected_users || 0);
      view.setStatus(`Слот удалён. Переназначено пользователей: ${affected}`, affected > 0 ? 'warning' : 'message');
      if (state.editingSlotId === slot.id) {
        resetEditing();
      }
      await load();
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось удалить слот', 'error');
      view.setBusy(false);
    }
  }

  async function submit() {
    const payload = view.getFormPayload();
    if (!payload.label || Number.isNaN(payload.hour) || Number.isNaN(payload.minute)) {
      view.setStatus('Заполните час, минуту и название слота', 'error');
      return;
    }
    if (payload.hour < 0 || payload.hour > 23 || payload.minute < 0 || payload.minute > 59) {
      view.setStatus('Некорректное время слота', 'error');
      return;
    }

    view.setBusy(true);
    try {
      const editingId = state.editingSlotId || view.getEditingSlotId();
      if (editingId) {
        await updateNotificationSlot(editingId, payload);
        view.setStatus('Слот обновлён', 'message');
      } else {
        await createNotificationSlot(payload);
        view.setStatus('Слот добавлен', 'message');
      }
      resetEditing();
      await load();
    } catch (error) {
      view.setStatus(error?.message || 'Не удалось сохранить слот', 'error');
      view.setBusy(false);
    }
  }

  view.bindSubmit(submit);
  view.bindCancel(() => {
    resetEditing();
    view.setStatus('Редактирование отменено', 'muted');
  });
  view.bindRefresh(load);

  load();

  return {
    reload: load,
  };
}
