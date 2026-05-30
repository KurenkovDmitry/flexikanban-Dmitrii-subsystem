import { Badge } from '../../../shared/ui/atoms/Badge/Badge';
import { Button } from '../../../shared/ui/atoms/Button/Button';
import { DataPreview } from '../../../shared/ui/atoms/DataPreview/DataPreview';
import { EmptyState } from '../../../shared/ui/atoms/EmptyState/EmptyState';
import { FieldShell, InputField, TextareaField } from '../../../shared/ui/atoms/Field/Field';
import { Panel } from '../../../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../../../shared/ui/atoms/StatusMessage/StatusMessage';
import { useKeysPage } from '../business/use-keys-page';

import './KeysPage.scss';

export function KeysPage() {
  const {
    detail,
    filterProvider,
    filterStatus,
    locked,
    payload,
    providers,
    rawEditor,
    rows,
    search,
    setFilterProvider,
    setFilterStatus,
    setRawEditor,
    setSearch,
    setUnlockToken,
    showDetails,
    status,
    submitLock,
    submitSave,
    submitToggle,
    submitUnlock,
    unlockToken,
  } = useKeysPage();

  return (
    <div className="page-grid keys-page">
      <Panel title="Key Manager" subtitle="Защищённый раздел для пулов ключей, raw JSON и диагностики конкретных записей.">
        {locked ? (
          <div className="page-grid__columns">
            <InputField
              label="Unlock token"
              value={unlockToken}
              onChange={(event) => setUnlockToken(event.target.value)}
              placeholder="Введите токен просмотра"
            />
            <div className="page-toolbar">
              <Button onClick={() => void submitUnlock()}>Открыть доступ</Button>
            </div>
          </div>
        ) : (
          <div className="page-toolbar">
            <Badge tone="info">Unlocked</Badge>
            <Button variant="secondary" onClick={() => void submitSave()}>
              Сохранить JSON
            </Button>
            <Button variant="danger" onClick={() => void submitLock()}>
              Заблокировать
            </Button>
          </div>
        )}
        <StatusMessage tone={locked ? 'warning' : 'info'}>{status}</StatusMessage>
      </Panel>

      {!locked ? (
        <div className="page-grid__columns page-grid__columns--wide">
          <Panel title="Filters & Raw JSON" subtitle="Фильтры по провайдерам и прямое редактирование сырой конфигурации.">
            <div className="page-form-grid">
              <FieldShell label="Provider">
                <select
                  className="ui-field__control"
                  value={filterProvider}
                  onChange={(event) => setFilterProvider(event.target.value)}
                >
                  <option value="all">Все</option>
                  {providers.map((provider) => (
                    <option key={provider.name} value={provider.name}>
                      {provider.name}
                    </option>
                  ))}
                </select>
              </FieldShell>
              <FieldShell label="Status">
                <select
                  className="ui-field__control"
                  value={filterStatus}
                  onChange={(event) => setFilterStatus(event.target.value)}
                >
                  <option value="all">Все</option>
                  <option value="active">active</option>
                  <option value="disabled">disabled</option>
                  <option value="missing">missing</option>
                  <option value="unknown">unknown</option>
                </select>
              </FieldShell>
              <InputField
                label="Search"
                value={search}
                onChange={(event) => setSearch(event.target.value)}
                placeholder="Поиск по значению ключа"
              />
            </div>
            <TextareaField
              label="Raw JSON"
              value={rawEditor}
              onChange={(event) => setRawEditor(event.target.value)}
              rows={18}
            />
          </Panel>

          <Panel title="Selected Detail" subtitle="Детальная диагностика конкретного ключа и состояния store.">
            <DataPreview>{detail}</DataPreview>
            {payload.store ? (
              <p className="keys-page__store-note">
                revision: {payload.store.revision ?? '—'} | updated: {payload.store.updated_at || '—'}
              </p>
            ) : null}
          </Panel>
        </div>
      ) : null}

      <Panel title="Provider Rows" subtitle="Активность, ошибки и ручные действия по ключам.">
        {!locked && rows.length ? (
          <table className="page-table">
            <thead>
              <tr>
                <th>Provider</th>
                <th>Key</th>
                <th>Status</th>
                <th>Calls</th>
                <th>Failures</th>
                <th>Actions</th>
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr key={`${row.provider}-${row.value}`}>
                  <td>{row.provider}</td>
                  <td className="keys-page__value">{row.value}</td>
                  <td>{row.status}</td>
                  <td>{row.calls}</td>
                  <td>{row.failures}</td>
                  <td>
                    <div className="page-toolbar">
                      {row.status === 'disabled' ? (
                        <Button
                          variant="secondary"
                          onClick={() => void submitToggle(row.provider, row.value, true)}
                        >
                          Включить
                        </Button>
                      ) : row.status === 'active' ? (
                        <Button
                          variant="secondary"
                          onClick={() => void submitToggle(row.provider, row.value, false)}
                        >
                          Выключить
                        </Button>
                      ) : null}
                      <Button variant="ghost" onClick={() => void showDetails(row.provider, row.value)}>
                        Подробнее
                      </Button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        ) : (
          <EmptyState
            title={locked ? 'Раздел заблокирован' : 'Нет строк под выбранные фильтры'}
            description={
              locked
                ? 'Введите корректный token просмотра, чтобы открыть key manager.'
                : 'Измените provider/status filter или проверьте raw конфигурацию.'
            }
          />
        )}
      </Panel>
    </div>
  );
}
