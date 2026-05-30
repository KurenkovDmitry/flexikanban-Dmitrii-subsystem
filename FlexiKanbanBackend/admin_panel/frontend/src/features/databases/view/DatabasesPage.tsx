import { useEffect } from 'react';

import { Badge } from '../../../shared/ui/atoms/Badge/Badge';
import { Button } from '../../../shared/ui/atoms/Button/Button';
import { EmptyState } from '../../../shared/ui/atoms/EmptyState/EmptyState';
import { InputField } from '../../../shared/ui/atoms/Field/Field';
import { Panel } from '../../../shared/ui/atoms/Panel/Panel';
import { StatusMessage } from '../../../shared/ui/atoms/StatusMessage/StatusMessage';
import type { AppConfig } from '../../../shared/types/app';
import { useDatabasesPage } from '../business/use-databases-page';

import './DatabasesPage.scss';

interface DatabasesPageProps {
  config: AppConfig;
}

export function DatabasesPage({ config }: DatabasesPageProps) {
  const requiresUnlock = config.features.adminerRequiresToken && !config.auth.ownerMode;
  const {
    closeInline,
    connections,
    loadConnections,
    lock,
    openFrames,
    openInline,
    setToken,
    status,
    token,
    unlock,
    unlocked,
  } = useDatabasesPage(requiresUnlock);

  useEffect(() => {
    if (!requiresUnlock && config.features.adminerAccessLevel !== 'none') {
      void loadConnections();
    }
  }, [config.features.adminerAccessLevel, requiresUnlock]);

  if (!config.features.adminerAvailable) {
    return (
      <div className="page-grid">
        <EmptyState title="Раздел недоступен" description="Подключения к базам данных пока не настроены." />
      </div>
    );
  }

  if (config.features.adminerAccessLevel === 'none') {
    return (
      <div className="page-grid">
        <EmptyState
          title="Доступ к БД отключён"
          description="Владелец панели отключил встроенный DB UI для роли admin. Доступ возвращается на странице Security владельца."
        />
      </div>
    );
  }

  return (
    <div className="page-grid databases-page">
      <Panel
        title="Базы данных"
        subtitle="Подключения к базам данных и встроенные окна Adminer собраны в одном месте."
        actions={
          unlocked ? (
            <div className="page-toolbar">
              <Button size="sm" variant="secondary" onClick={() => void loadConnections()}>
                Обновить подключения
              </Button>
              {requiresUnlock ? (
                <Button size="sm" variant="danger" onClick={() => void lock()}>
                  Заблокировать
                </Button>
              ) : null}
            </div>
          ) : null
        }
      >
        {requiresUnlock && !unlocked ? (
          <div className="databases-page__unlock">
            <InputField
              label="Adminer token"
              type="password"
              revealable
              value={token}
              onChange={(event) => setToken(event.target.value)}
              placeholder="Введите токен доступа"
            />
            <div className="page-toolbar">
              <Button onClick={() => void unlock()}>Разблокировать</Button>
            </div>
          </div>
        ) : unlocked ? (
          <div className="databases-page__summary">
            <Badge tone={config.features.adminerAccessLevel === 'write' ? 'success' : 'warning'}>
              {config.features.adminerAccessLevel === 'write' ? 'Доступ открыт' : 'Только чтение'}
            </Badge>
            <span>
              {config.auth.ownerMode
                ? 'Владелец открывает DB UI без отдельной разблокировки. Права admin настраиваются отдельно на странице Security.'
                : config.features.adminerAccessLevel === 'write'
                  ? 'Открывайте подключения во встроенной панели или в новой вкладке. Если нужен другой режим для admin, он задаётся владельцем в Security.'
                : 'Режим read-only разрешает только просмотр и блокирует изменяющие запросы через прокси. Токен лишь разблокирует UI, но не повышает уровень прав.'}
            </span>
          </div>
        ) : null}
        <StatusMessage tone="info">{status}</StatusMessage>
      </Panel>

      <Panel title="Подключения" subtitle="Подключения можно открыть в панели или в отдельной вкладке.">
        {connections.length ? (
          <div className="databases-page__connection-grid">
            {connections.map((connection) => (
              <article key={connection.slug} className="databases-page__connection-card">
                <div className="databases-page__connection-head">
                  <h3 className="databases-page__connection-title">{connection.name}</h3>
                  <Badge tone="info">{connection.driver}</Badge>
                </div>
                <dl className="databases-page__meta">
                  <div>
                    <dt>Server</dt>
                    <dd>{connection.server}</dd>
                  </div>
                  <div>
                    <dt>Database</dt>
                    <dd>{connection.database || '—'}</dd>
                  </div>
                  <div>
                    <dt>User</dt>
                    <dd>{connection.username || '—'}</dd>
                  </div>
                </dl>
                <div className="page-toolbar databases-page__connection-actions">
                  <Button size="sm" onClick={() => openInline(connection)}>
                    Открыть в панели
                  </Button>
                  <a className="databases-page__link" href={connection.url} target="_blank" rel="noreferrer">
                    Новая вкладка
                  </a>
                </div>
              </article>
            ))}
          </div>
        ) : (
          <EmptyState title="Подключения не загружены" description="Разблокируйте Adminer или обновите список." />
        )}
      </Panel>

      {openFrames.length ? (
        <Panel title="Открытые окна" subtitle="Можно держать открытыми несколько подключений одновременно.">
          <div className="databases-page__frames">
            {openFrames.map((connection) => (
              <article key={connection.slug} className="ui-panel databases-page__frame-card">
                <div className="page-toolbar databases-page__frame-toolbar">
                  <div className="databases-page__frame-heading">
                    <strong>{connection.name}</strong>
                    <Badge tone="default">{connection.slug}</Badge>
                  </div>
                  <Button size="sm" variant="ghost" onClick={() => closeInline(connection)}>
                    Закрыть
                  </Button>
                </div>
                <iframe className="page-code-frame" src={connection.url} title={connection.name} loading="lazy" />
              </article>
            ))}
          </div>
        </Panel>
      ) : null}
    </div>
  );
}
