import type { AppConfig } from '../../../shared/types/app';
import type { OverviewCard } from '../types/overview.types';

/**
 * Build the landing page summary cards from runtime feature flags.
 */
export function buildOverviewCards(config: AppConfig): OverviewCard[] {
  const cards: OverviewCard[] = [
    {
      label: 'Monitoring',
      value: `${config.monitoring.services.length} сервисов`,
      detail: 'Логи, Grafana и Swagger-просмотр в одном разделе.',
      href: '/monitoring',
    },
    {
      label: 'Security',
      value: config.auth.ownerMode ? 'Владелец' : config.auth.role,
      detail: config.auth.ownerMode
        ? 'Управление ролями администраторов и доверенными клиентами.'
        : 'Доступны инструменты администратора.',
      href: '/security',
    },
  ];

  if (config.features.moderationEnabled) {
    cards.push({
      label: 'Moderation',
      value: config.moderation.eodRecheckTime,
      detail: 'Словарь терминов, состояния blur и окно EOD-перепроверки.',
      href: '/moderation',
    });
  }

  if (config.features.notificationGridEnabled) {
    cards.push({
      label: 'Notifications',
      value: 'Расписание',
      detail: 'Редактирование временных слотов и контроль затронутых пользователей.',
      href: '/notifications',
    });
  }

  if (config.features.keysEnabled) {
    cards.push({
      label: 'API Keys',
      value: 'Защищено',
      detail: 'Токенизированный доступ к пулу ключей и деталям провайдеров.',
      href: '/keys',
    });
  }

  if (config.features.adminerAvailable && config.features.adminerAccessLevel !== 'none') {
    cards.push({
      label: 'Databases',
      value:
        config.features.adminerAccessLevel === 'write'
          ? config.features.adminerRequiresToken
            ? 'Полный доступ по токену'
            : 'Полный доступ'
          : 'Только чтение',
      detail: 'Подключения к базам данных и служебным интерфейсам.',
      href: '/databases',
    });
  }

  cards.push({
    label: 'Docs',
    value: 'Документация',
    detail: 'Материалы, поиск и быстрые переходы по разделам.',
    href: '/docs',
  });

  return cards;
}
