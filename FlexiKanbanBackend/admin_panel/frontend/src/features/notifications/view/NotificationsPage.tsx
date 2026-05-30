import { formatTime } from '../../../shared/lib/format';
import { Badge } from '../../../shared/ui/atoms/Badge/Badge';
import { Button } from '../../../shared/ui/atoms/Button/Button';
import { EmptyState } from '../../../shared/ui/atoms/EmptyState/EmptyState';
import { InputField } from '../../../shared/ui/atoms/Field/Field';
import { Panel } from '../../../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../../../shared/ui/atoms/StatusMessage/StatusMessage';
import { useNotificationsPage } from '../business/use-notifications-page';

import './NotificationsPage.scss';

export function NotificationsPage() {
  const { editingId, form, remove, resetForm, setForm, slots, startEdit, status, submit } =
    useNotificationsPage();

  return (
    <div className="page-grid notifications-page">
      <Panel
        title="Notification Grid"
        subtitle="Редактор временных слотов собран в более плотный layout без лишнего воздуха."
      >
        <div className="notifications-page__layout">
          <div className="notifications-page__editor">
            <div className="page-form-grid notifications-page__form-grid">
              <InputField
                label="Hour"
                type="number"
                min={0}
                max={23}
                value={String(form.hour)}
                onChange={(event) => setForm((state) => ({ ...state, hour: Number(event.target.value) }))}
              />
              <InputField
                label="Minute"
                type="number"
                min={0}
                max={59}
                value={String(form.minute)}
                onChange={(event) => setForm((state) => ({ ...state, minute: Number(event.target.value) }))}
              />
              <InputField
                className="notifications-page__label-field"
                label="Label"
                value={form.label}
                onChange={(event) => setForm((state) => ({ ...state, label: event.target.value }))}
                placeholder="Morning digest"
              />
            </div>
            <div className="notifications-page__editor-meta">
              <Badge tone="info">{formatTime(form.hour, form.minute)}</Badge>
              <span>{editingId ? 'Редактирование существующего слота' : 'Создание нового слота'}</span>
            </div>
            <div className="page-toolbar notifications-page__form-actions">
              <Button size="sm" onClick={() => void submit()}>
                {editingId ? 'Обновить слот' : 'Создать слот'}
              </Button>
              <Button size="sm" variant="secondary" onClick={resetForm}>
                Сбросить
              </Button>
            </div>
            <StatusMessage tone="info">{status}</StatusMessage>
          </div>

          <div className="notifications-page__slots">
            {slots.length ? (
              <div className="notifications-page__slot-grid">
                {slots.map((slot) => (
                  <article
                    key={slot.id}
                    className={
                      slot.id === editingId
                        ? 'notifications-page__slot-card notifications-page__slot-card--active'
                        : 'notifications-page__slot-card'
                    }
                  >
                    <div className="notifications-page__slot-head">
                      <Badge tone="info">{formatTime(slot.hour, slot.minute)}</Badge>
                      <span className="notifications-page__slot-id">{slot.id}</span>
                    </div>
                    <h3 className="notifications-page__slot-title">{slot.label}</h3>
                    <div className="page-toolbar notifications-page__slot-actions">
                      <Button size="sm" variant="secondary" onClick={() => startEdit(slot)}>
                        Изменить
                      </Button>
                      <Button size="sm" variant="danger" onClick={() => void remove(slot)}>
                        Удалить
                      </Button>
                    </div>
                  </article>
                ))}
              </div>
            ) : (
              <EmptyState title="Grid пуст" description="Создайте первый временной слот через форму слева." />
            )}
          </div>
        </div>
      </Panel>
    </div>
  );
}
