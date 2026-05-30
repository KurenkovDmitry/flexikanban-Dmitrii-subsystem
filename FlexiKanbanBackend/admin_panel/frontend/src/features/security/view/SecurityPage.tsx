import { Badge } from '../../../shared/ui/atoms/Badge/Badge';
import { EmptyState } from '../../../shared/ui/atoms/EmptyState/EmptyState';
import { Button } from '../../../shared/ui/atoms/Button/Button';
import { DataPreview } from '../../../shared/ui/atoms/DataPreview/DataPreview';
import { InputField, ToggleField } from '../../../shared/ui/atoms/Field/Field';
import { Panel } from '../../../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../../../shared/ui/atoms/StatusMessage/StatusMessage';
import type { AppConfig } from '../../../shared/types/app';
import { useSecurityPage } from '../business/use-security-page';

import './SecurityPage.scss';

interface SecurityPageProps {
  config: AppConfig;
}

export function SecurityPage({ config }: SecurityPageProps) {
  const {
    adminEmail,
    admins,
    dbAccessPolicy,
    output,
    setAdminEmail,
    setSsoForm,
    ssoClients,
    ssoForm,
    ssoMetadata,
    status,
    submitAdminGrant,
    submitAdminRevoke,
    submitSsoCreate,
    updateDbAccess,
    toggleClient,
    rotateClient,
    removeClient,
  } = useSecurityPage();

  if (!config.auth.ownerMode) {
    return (
      <div className="page-grid">
        <EmptyState
          title="Раздел владельца"
          description="Эта страница доступна только владельцу панели. Для администраторов раздел закрыт."
        />
      </div>
    );
  }

  return (
    <div className="page-grid security-page">
      <StatusMessage tone="info">{status}</StatusMessage>

      <div className="page-grid__columns">
        <Panel title="Admin Roles" subtitle="Выдача и отзыв прав администратора для существующих аккаунтов.">
          <div className="page-form-grid">
            <InputField
              label="Email пользователя"
              value={adminEmail}
              onChange={(event) => setAdminEmail(event.target.value)}
              placeholder="admin@example.com"
            />
          </div>
          <div className="page-toolbar">
            <Button onClick={() => void submitAdminGrant()}>Выдать admin</Button>
          </div>
          {admins.length ? (
            <table className="page-table">
              <thead>
                <tr>
                  <th>Email</th>
                  <th>User ID</th>
                  <th>Roles</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {admins.map((admin) => (
                  <tr key={admin.email}>
                    <td>{admin.email}</td>
                    <td>{admin.user_id || '—'}</td>
                    <td>{admin.roles?.join(', ') || '—'}</td>
                    <td>
                      <Button size="sm" variant="danger" onClick={() => void submitAdminRevoke(admin.email)}>
                        Забрать role
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          ) : (
            <EmptyState title="Admin-аккаунтов нет" description="Список пуст или данные ещё не загружены." />
          )}
        </Panel>

        <Panel
          title="Database Access"
          subtitle="Владелец задаёт режим доступа admin к встроенному DB UI: без доступа или изменение."
        >
          <div className="security-page__db-policy">
            <article className="security-page__db-policy-card">
              <div className="security-page__db-policy-head">
                <strong>Owner</strong>
                <Badge tone="success">{dbAccessPolicy.owner}</Badge>
              </div>
              <p className="security-page__db-policy-copy">Владелец всегда имеет полный доступ к DB UI.</p>
            </article>

            <article className="security-page__db-policy-card">
              <div className="security-page__db-policy-head">
                <strong>Admin</strong>
                <Badge tone={dbAccessPolicy.admin === 'write' ? 'success' : 'danger'}>
                  {dbAccessPolicy.admin}
                </Badge>
              </div>
              <p className="security-page__db-policy-copy">
                Токен только разблокирует интерфейс. Реальные права задаёт владелец:
                {' '}
                <code>write</code>
                {' '}
                даёт полный доступ,
                {' '}
                <code>none</code>
                {' '}
                полностью скрывает БД для роли admin. Режим
                {' '}
                <code>read</code>
                {' '}
                скрыт из UI, потому что не реализован.
              </p>
              <div className="page-toolbar security-page__db-actions">
                <Button
                  size="sm"
                  variant={dbAccessPolicy.admin === 'none' ? 'primary' : 'secondary'}
                  onClick={() => void updateDbAccess('none')}
                >
                  Нет доступа
                </Button>
                <Button
                  size="sm"
                  variant={dbAccessPolicy.admin === 'write' ? 'primary' : 'secondary'}
                  onClick={() => void updateDbAccess('write')}
                >
                  Изменение
                </Button>
              </div>
            </article>
          </div>
        </Panel>
      </div>

      <div className="page-grid__columns">
        <Panel title="SSO Metadata" subtitle="Параметры подключения для доверенных клиентов и внешних интеграций.">
          <div className="security-page__meta-list">
            {Object.entries(ssoMetadata)
              .filter(([, value]) => Boolean(value))
              .map(([key, value]) => (
                <article key={key} className="ui-empty-state">
                  <h3 className="ui-empty-state__title">{key}</h3>
                  <p className="ui-empty-state__description">{String(value)}</p>
                </article>
              ))}
          </div>
        </Panel>
      </div>

      <div className="page-grid__columns">
        <Panel title="Create Trusted Client" subtitle="Создание доверенного клиента для устройств и внешних сервисов.">
          <div className="page-form-grid">
            <InputField
              label="Display name"
              value={ssoForm.displayName}
              onChange={(event) => setSsoForm((state) => ({ ...state, displayName: event.target.value }))}
            />
            <InputField
              label="Description"
              value={ssoForm.description}
              onChange={(event) => setSsoForm((state) => ({ ...state, description: event.target.value }))}
            />
          </div>
          <ToggleField
            label="Introspection"
            checked={ssoForm.allowIntrospection}
            description="Разрешить introspection для этого trusted client."
            onChange={(event) => setSsoForm((state) => ({ ...state, allowIntrospection: event.target.checked }))}
          />
          <Button onClick={() => void submitSsoCreate()}>Создать trusted client</Button>
          <DataPreview>{output}</DataPreview>
        </Panel>

        <Panel title="Trusted Clients" subtitle="Включение, ротация секрета и удаление клиентских учёток.">
          {ssoClients.length ? (
            <div className="security-page__client-list">
              {ssoClients.map((client) => (
                <article key={client.clientId} className="ui-empty-state">
                  <h3 className="ui-empty-state__title">{client.displayName || client.clientId}</h3>
                  <p className="ui-empty-state__description">
                    id: {client.clientId}
                    <br />
                    active: {client.active ? 'yes' : 'no'}
                    <br />
                    introspection: {client.allowIntrospection ? 'enabled' : 'disabled'}
                    <br />
                    description: {client.description || '—'}
                  </p>
                  <div className="page-toolbar">
                    <Button size="sm" variant="secondary" onClick={() => void toggleClient(client)}>
                      {client.active ? 'Отключить' : 'Включить'}
                    </Button>
                    <Button size="sm" variant="secondary" onClick={() => void rotateClient(client)}>
                      Ротировать секрет
                    </Button>
                    <Button size="sm" variant="danger" onClick={() => void removeClient(client)}>
                      Удалить
                    </Button>
                  </div>
                </article>
              ))}
            </div>
          ) : (
            <EmptyState title="Trusted clients пусты" description="Создайте первый клиент через форму слева." />
          )}
        </Panel>
      </div>
    </div>
  );
}
