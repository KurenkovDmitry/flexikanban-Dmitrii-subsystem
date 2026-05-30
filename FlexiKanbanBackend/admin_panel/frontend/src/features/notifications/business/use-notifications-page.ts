import { useEffect, useState } from 'react';

import { formatTime } from '../../../shared/lib/format';
import {
  createNotificationSlot,
  deleteNotificationSlot,
  fetchNotificationGrid,
  updateNotificationSlot,
} from '../api/notifications-api';
import type { NotificationSlot } from '../types/notifications.types';

/**
 * Manage the notification slot editor in its own page.
 */
export function useNotificationsPage() {
  const [slots, setSlots] = useState<NotificationSlot[]>([]);
  const [status, setStatus] = useState('Загрузка notification grid...');
  const [editingId, setEditingId] = useState('');
  const [form, setForm] = useState({
    hour: 9,
    minute: 0,
    label: '',
  });

  async function loadSlots() {
    setStatus('Загрузка notification grid...');
    try {
      const payload = await fetchNotificationGrid();
      const nextSlots = (payload.slots || []).slice().sort((left, right) =>
        formatTime(left.hour, left.minute).localeCompare(formatTime(right.hour, right.minute)),
      );
      setSlots(nextSlots);
      setStatus(`Слотов загружено: ${nextSlots.length}.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось загрузить grid.');
    }
  }

  useEffect(() => {
    void loadSlots();
  }, []);

  function startEdit(slot: NotificationSlot) {
    setEditingId(slot.id);
    setForm({
      hour: slot.hour,
      minute: slot.minute,
      label: slot.label,
    });
  }

  function resetForm() {
    setEditingId('');
    setForm({ hour: 9, minute: 0, label: '' });
  }

  async function submit() {
    if (!form.label.trim()) {
      setStatus('Укажите label для слота.');
      return;
    }

    const payload = {
      hour: Number(form.hour),
      minute: Number(form.minute),
      label: form.label.trim(),
    };

    setStatus(editingId ? 'Обновление слота...' : 'Создание слота...');
    try {
      if (editingId) {
        await updateNotificationSlot(editingId, payload);
      } else {
        await createNotificationSlot(payload);
      }
      resetForm();
      await loadSlots();
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось сохранить слот.');
    }
  }

  async function remove(slot: NotificationSlot) {
    if (!window.confirm(`Удалить слот ${slot.label || formatTime(slot.hour, slot.minute)}?`)) {
      return;
    }

    setStatus(`Удаление ${slot.label}...`);
    try {
      const payload = await deleteNotificationSlot(slot.id);
      await loadSlots();
      const affectedUsers = Number(payload.affected_users || 0);
      setStatus(`Слот удалён. Переназначено пользователей: ${affectedUsers}.`);
    } catch (error) {
      setStatus(error instanceof Error ? error.message : 'Не удалось удалить слот.');
    }
  }

  return {
    editingId,
    form,
    remove,
    resetForm,
    setForm,
    slots,
    startEdit,
    status,
    submit,
  };
}
