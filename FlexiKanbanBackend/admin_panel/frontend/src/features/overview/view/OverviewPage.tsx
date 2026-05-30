import { StatCard } from '../../../shared/ui/atoms/StatCard/StatCard';
import type { AppConfig } from '../../../shared/types/app';
import { buildOverviewCards } from '../business/build-overview-cards';

import './OverviewPage.scss';

interface OverviewPageProps {
  config: AppConfig;
}

export function OverviewPage({ config }: OverviewPageProps) {
  const cards = buildOverviewCards(config);

  return (
    <div className="page-grid overview-page">
      <section className="overview-page__hero">
        <div className="overview-page__hero-copy">
          <span className="overview-page__eyebrow">Панель управления</span>
          <h1 className="overview-page__title">Разделённая админка по функциональным страницам</h1>
          <p className="overview-page__description">
            Основные инструменты разнесены по отдельным разделам, чтобы с ними было проще работать
            и быстрее находить нужные действия.
          </p>
        </div>

        <div className="overview-page__hero-meta">
          <div>
            <span className="overview-page__meta-label">Роль</span>
            <strong>{config.auth.role}</strong>
          </div>
          <div>
            <span className="overview-page__meta-label">Владелец</span>
            <strong>{config.auth.ownerMode ? 'да' : 'нет'}</strong>
          </div>
          <div>
            <span className="overview-page__meta-label">Спецификации</span>
            <strong>{config.monitoring.swaggerSources.length}</strong>
          </div>
        </div>
      </section>

      <section className="overview-page__cards page-grid__columns page-grid__columns--triple">
        {cards.map((card) => (
          <StatCard
            key={card.href}
            label={card.label}
            value={card.value}
            detail={card.detail}
          />
        ))}
      </section>
    </div>
  );
}
