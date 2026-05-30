import type { ReactNode } from 'react';

import { classNames } from '../../../lib/class-names';

import './Badge.scss';

type BadgeTone = 'default' | 'success' | 'warning' | 'danger' | 'info';

interface BadgeProps {
  children: ReactNode;
  tone?: BadgeTone;
}

export function Badge({ children, tone = 'default' }: BadgeProps) {
  return <span className={classNames('ui-badge', `ui-badge--${tone}`)}>{children}</span>;
}
