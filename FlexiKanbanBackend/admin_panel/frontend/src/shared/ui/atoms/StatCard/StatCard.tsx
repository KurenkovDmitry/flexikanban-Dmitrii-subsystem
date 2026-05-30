import type { ReactNode } from 'react';

import './StatCard.scss';

interface StatCardProps {
  label: string;
  value: string;
  detail?: string;
  action?: ReactNode;
}

export function StatCard({ action, detail, label, value }: StatCardProps) {
  return (
    <article className="ui-stat-card">
      <span className="ui-stat-card__label">{label}</span>
      <strong className="ui-stat-card__value">{value}</strong>
      {detail ? <p className="ui-stat-card__detail">{detail}</p> : null}
      {action ? <div className="ui-stat-card__action">{action}</div> : null}
    </article>
  );
}
