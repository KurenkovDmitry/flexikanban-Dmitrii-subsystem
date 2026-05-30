import { Button } from '../../../shared/ui/atoms/Button/Button';
import { DataPreview } from '../../../shared/ui/atoms/DataPreview/DataPreview';
import { EmptyState } from '../../../shared/ui/atoms/EmptyState/EmptyState';
import { InputField, SelectField } from '../../../shared/ui/atoms/Field/Field';
import { Panel } from '../../../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../../../shared/ui/atoms/StatusMessage/StatusMessage';
import { formatDateTime } from '../../../shared/lib/format';
import { useUserAccessPage } from '../business/use-user-access-page';

export function UserAccessPage() {
  const {
    accessScope,
    approveUrl,
    deliveryChannel,
    expiresHours,
    history,
    insights,
    insightsJson,
    loadHistory,
    loadInsights,
    reason,
    requestAccess,
    setAccessScope,
    setDeliveryChannel,
    setExpiresHours,
    setReason,
    setUserId,
    simulation,
    simulationJson,
    startSimulation,
    status,
    userId,
  } = useUserAccessPage();

  return (
    <div className="page-grid">
      <div className="page-grid__columns">
        <Panel title="Consent Request" subtitle="Администратор получает только безопасную сводку и только после явного подтверждения пользователя.">
          <div className="page-form-grid">
            <InputField
              label="User ID"
              value={userId}
              onChange={(event) => setUserId(event.target.value)}
              placeholder="UUID пользователя"
            />
            <InputField
              label="Причина"
              value={reason}
              onChange={(event) => setReason(event.target.value)}
              placeholder="Например: поддержка инцидента"
            />
            <SelectField
              label="Тип доступа"
              value={accessScope}
              onChange={(event) => setAccessScope(event.target.value as typeof accessScope)}
            >
              <option value="insights">Сводка</option>
              <option value="simulate">Симуляция</option>
              <option value="delete">Delete-доступ</option>
            </SelectField>
            <SelectField
              label="Канал доставки"
              value={deliveryChannel}
              onChange={(event) => setDeliveryChannel(event.target.value as typeof deliveryChannel)}
            >
              <option value="email">Email</option>
              <option value="notification">Уведомление</option>
            </SelectField>
            <InputField
              label="TTL, часы"
              type="number"
              min={1}
              max={720}
              value={expiresHours}
              onChange={(event) => setExpiresHours(event.target.value)}
              placeholder="24"
            />
          </div>
          <div className="page-toolbar">
            <Button onClick={() => void requestAccess()}>Запросить доступ</Button>
            <Button variant="secondary" onClick={() => void loadHistory()}>
              История
            </Button>
            <Button variant="secondary" onClick={() => void loadInsights()}>
              Сводка
            </Button>
            <Button variant="secondary" onClick={() => void startSimulation()}>
              Симуляция
            </Button>
          </div>
          <StatusMessage tone="info">{status}</StatusMessage>
          <DataPreview>{approveUrl || 'Approval link появится после создания запроса.'}</DataPreview>
        </Panel>

        <Panel title="Project Insights" subtitle={insights?.note || 'Backend вернёт только разрешённую summary-структуру.'}>
          <DataPreview>{insightsJson}</DataPreview>
        </Panel>

        <Panel
          title="Simulation Session"
          subtitle={simulation?.note || 'После подтверждённого simulate-consent админ получает временный токен от имени пользователя.'}
        >
          <DataPreview>{simulationJson}</DataPreview>
        </Panel>
      </div>

      <Panel title="Request History" subtitle="Каждый запрос доступа хранится отдельно и виден как audit trail.">
        {history.length ? (
          <div className="page-grid__columns page-grid__columns--triple">
            {history.map((request) => (
              <article key={request.id || request.token} className="ui-empty-state">
                <h3 className="ui-empty-state__title">{request.status || 'pending'}</h3>
                <p className="ui-empty-state__description">
                  created: {formatDateTime(request.created_at)}
                  <br />
                  expires: {formatDateTime(request.expires_at)}
                  <br />
                  scope: {request.access_scope || 'insights'}
                  <br />
                  channel: {request.delivery_channel || 'email'}
                  <br />
                  delivery: {request.delivery_status || 'pending'}
                  <br />
                  by: {request.requested_by || '—'}
                  <br />
                  reason: {request.reason || '—'}
                </p>
              </article>
            ))}
          </div>
        ) : (
          <EmptyState
            title="История пока пустая"
            description="Сначала запросите consent или введите UUID пользователя для чтения audit trail."
          />
        )}
      </Panel>
    </div>
  );
}
