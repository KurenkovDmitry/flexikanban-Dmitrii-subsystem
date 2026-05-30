import { Badge } from '../../../shared/ui/atoms/Badge/Badge';
import { Button } from '../../../shared/ui/atoms/Button/Button';
import { EmptyState } from '../../../shared/ui/atoms/EmptyState/EmptyState';
import { FieldShell, InputField, ToggleField } from '../../../shared/ui/atoms/Field/Field';
import { Panel } from '../../../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../../../shared/ui/atoms/StatusMessage/StatusMessage';
import { formatDateTime } from '../../../shared/lib/format';
import { useModerationPage } from '../business/use-moderation-page';

import './ModerationPage.scss';

interface ModerationPageProps {
  eodTime: string;
}

export function ModerationPage({ eodTime }: ModerationPageProps) {
  const {
    blurEnabled,
    eodTime: moderationEodTime,
    imageFile,
    imageInputKey,
    imageHash,
    images,
    removeImage,
    removeTerm,
    setBlurEnabled,
    setImageFile,
    setImageHash,
    setSeverity,
    setTerm,
    severity,
    states,
    status,
    submitImageFile,
    submitImageHash,
    submitTerm,
    term,
    terms,
    toggleSeverity,
  } = useModerationPage(eodTime);
  const hardTermsCount = terms.filter((item) => item.severity === 'hard').length;
  const softTermsCount = terms.length - hardTermsCount;

  return (
    <div className="page-grid moderation-page">
      <Panel
        title="Moderation Dictionary"
        subtitle="Словарь терминов и просмотр blurred states собраны в одном компактном разделе."
        actions={<Badge tone="info">EOD {moderationEodTime}</Badge>}
      >
        <div className="page-form-grid">
          <InputField
            label="Term"
            value={term}
            onChange={(event) => setTerm(event.target.value)}
            placeholder="bad word"
          />
          <FieldShell label="Severity">
            <select
              className="ui-field__control"
              value={severity}
              onChange={(event) => setSeverity(event.target.value as 'hard' | 'soft')}
            >
              <option value="hard">hard</option>
              <option value="soft">soft</option>
            </select>
          </FieldShell>
        </div>
        <div className="moderation-page__controls">
          <ToggleField
            className="moderation-page__toggle"
            label="Blur sensitive text"
            checked={blurEnabled}
            description="Скрывать raw/moderated текст при ревью и показывать только по запросу."
            onChange={(event) => setBlurEnabled(event.target.checked)}
          />
          <div className="page-toolbar">
            <Button onClick={() => void submitTerm()}>Сохранить термин</Button>
          </div>
        </div>
        <div className="moderation-page__status-row">
          <Badge tone={blurEnabled ? 'warning' : 'success'}>{blurEnabled ? 'Blur on' : 'Blur off'}</Badge>
          <StatusMessage tone="info">{status}</StatusMessage>
        </div>
      </Panel>

      <Panel
        title="Terms"
        subtitle="Словарь собран в плотные карточки без пустого пространства и узких колонок."
        actions={
          <div className="page-toolbar moderation-page__term-summary">
            <Badge tone="danger">hard {hardTermsCount}</Badge>
            <Badge tone="warning">soft {softTermsCount}</Badge>
          </div>
        }
      >
        {terms.length ? (
          <div className="moderation-page__term-list">
            {terms.map((item) => (
              <article key={item.normalized} className="moderation-page__term-card">
                <div className="moderation-page__term-head">
                  <div className="moderation-page__term-copy">
                    <strong className={blurEnabled ? 'moderation-page__sensitive' : ''}>{item.term}</strong>
                    <span
                      className={
                        blurEnabled
                          ? 'moderation-page__term-meta moderation-page__sensitive'
                          : 'moderation-page__term-meta'
                      }
                    >
                      {item.normalized}
                    </span>
                  </div>
                  <div className="page-toolbar moderation-page__term-badges">
                    <Badge tone={item.severity === 'hard' ? 'danger' : 'warning'}>{item.severity}</Badge>
                    {item.source ? <Badge tone="default">{item.source}</Badge> : null}
                  </div>
                </div>
                <div className="page-toolbar moderation-page__actions">
                  <Button size="sm" variant="secondary" onClick={() => void toggleSeverity(item)}>
                    Сделать {item.severity === 'hard' ? 'soft' : 'hard'}
                  </Button>
                  <Button size="sm" variant="danger" onClick={() => void removeTerm(item)}>
                    Удалить
                  </Button>
                </div>
              </article>
            ))}
          </div>
        ) : (
          <EmptyState title="Словарь пуст" description="Добавьте первый термин через форму выше." />
        )}
      </Panel>

      <Panel
        title="Blocked Images"
        subtitle="Основной сценарий для админки: загрузить изображение, чтобы backend сам посчитал нужные hash. Ручной ввод оставлен как запасной режим."
        actions={<Badge tone="warning">{images.length}</Badge>}
      >
        <div className="page-form-grid">
          <FieldShell label="Image File">
            <input
              key={imageInputKey}
              className="ui-field__control"
              type="file"
              accept="image/*"
              onChange={(event) => setImageFile(event.target.files?.[0] ?? null)}
            />
          </FieldShell>
          <InputField
            label="Manual Hash"
            value={imageHash}
            onChange={(event) => setImageHash(event.target.value)}
            placeholder="dhash:0123456789abcdef"
          />
        </div>
        <div className="moderation-page__image-hint">
          <Badge tone={imageFile ? 'info' : 'default'}>{imageFile ? imageFile.name : 'Файл не выбран'}</Badge>
          <span className="moderation-page__term-meta">
            При upload сервис добавит в словарь `sha256` и `dhash`. Поле `Manual Hash` оставлено для ручного точечного ввода.
          </span>
        </div>
        <div className="page-toolbar">
          <Button onClick={() => void submitImageFile()} disabled={!imageFile}>
            Сохранить изображение
          </Button>
          <Button variant="secondary" onClick={() => void submitImageHash()}>
            Сохранить manual hash
          </Button>
        </div>
        {images.length ? (
          <div className="moderation-page__term-list">
            {images.map((item) => (
              <article key={item.hash} className="moderation-page__term-card">
                <div className="moderation-page__term-head">
                  <div className="moderation-page__term-copy">
                    <strong>{item.hash}</strong>
                  </div>
                  <div className="page-toolbar moderation-page__term-badges">
                    {item.source ? <Badge tone="default">{item.source}</Badge> : null}
                  </div>
                </div>
                <div className="page-toolbar moderation-page__actions">
                  <Button size="sm" variant="danger" onClick={() => void removeImage(item)}>
                    Удалить
                  </Button>
                </div>
              </article>
            ))}
          </div>
        ) : (
          <EmptyState
            title="Список image hash пуст"
            description="Загрузите изображение или добавьте hash вручную через форму выше."
          />
        )}
      </Panel>

      <Panel
        title="Blurred States"
        subtitle="Карточки с разделением original и moderated вместо широкой таблицы."
        actions={<Badge tone="info">{states.length}</Badge>}
      >
        {states.length ? (
          <div className="moderation-page__state-list">
            {states.map((state, index) => (
              <article key={`${state.entity_id}-${state.field_name}-${index}`} className="moderation-page__state-card">
                <div className="moderation-page__state-head">
                  <div className="moderation-page__state-copy">
                    <strong>{state.field_name || '—'}</strong>
                    <span className="moderation-page__state-meta">
                      {`${state.entity_type || '—'}:${state.entity_id || '—'}`}
                    </span>
                  </div>
                  <div className="page-toolbar moderation-page__term-badges">
                    {state.payload_type ? <Badge tone="default">{state.payload_type}</Badge> : null}
                    {typeof state.needs_blur === 'boolean' ? (
                      <Badge tone={state.needs_blur ? 'warning' : 'success'}>
                        {state.needs_blur ? 'blur' : 'clean'}
                      </Badge>
                    ) : null}
                    {state.source_service ? <Badge tone="info">{state.source_service}</Badge> : null}
                    <Badge tone="default">{formatDateTime(state.updated_at)}</Badge>
                  </div>
                </div>
                {state.payload_type === 'image' ? (
                  <div className="moderation-page__state-texts">
                    <section className="moderation-page__state-block">
                      <span className="moderation-page__state-label">Image Hash</span>
                      <p className="moderation-page__state-content">{state.image_hash || '—'}</p>
                    </section>
                    <section className="moderation-page__state-block">
                      <span className="moderation-page__state-label">Image Status</span>
                      <p className="moderation-page__state-content">{state.image_status || '—'}</p>
                    </section>
                  </div>
                ) : (
                  <div className="moderation-page__state-texts">
                    <section className="moderation-page__state-block">
                      <span className="moderation-page__state-label">Original</span>
                      <p
                        className={
                          blurEnabled
                            ? 'moderation-page__state-content moderation-page__sensitive'
                            : 'moderation-page__state-content'
                        }
                      >
                        {state.raw_text || '—'}
                      </p>
                    </section>
                    <section className="moderation-page__state-block">
                      <span className="moderation-page__state-label">Moderated</span>
                      <p
                        className={
                          blurEnabled
                            ? 'moderation-page__state-content moderation-page__sensitive'
                            : 'moderation-page__state-content'
                        }
                      >
                        {state.moderated_text || '—'}
                      </p>
                    </section>
                  </div>
                )}
              </article>
            ))}
          </div>
        ) : (
          <EmptyState title="Blurred states пусты" description="Backend не вернул поля с blur для текущего окна." />
        )}
      </Panel>
    </div>
  );
}
